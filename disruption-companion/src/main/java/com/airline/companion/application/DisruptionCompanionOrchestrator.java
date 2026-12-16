package com.airline.companion.application;

import com.airline.companion.application.ports.out.*;
import com.airline.companion.domain.guardrail.NotificationValidator;
import com.airline.companion.domain.guardrail.PiiSanitizer;
import com.airline.companion.domain.model.*;
import com.airline.companion.domain.outcome.*;
import com.airline.companion.domain.policy.PolicyEvaluatorEngine;
import com.airline.companion.domain.service.ConnectionImpactAnalyzer;
import com.airline.companion.domain.service.EventReconciler;
import com.airline.companion.domain.service.OptionSelector;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

public class DisruptionCompanionOrchestrator {

    private static final Logger log = LoggerFactory.getLogger(DisruptionCompanionOrchestrator.class);
    private static final String MISSING_PENALTY = "fare_conditions.change_penalty_amount";
    private static final String REBOOK_NO_FEE = "REBOOK_NO_FEE";

    private final TripContextPort tripContextPort;
    private final OperationalEventsPort operationalEventsPort;
    private final PolicyRulesPort policyRulesPort;
    private final EligibleOptionsPort eligibleOptionsPort;
    private final RebookingActionPort rebookingActionPort;
    private final HumanCasePort humanCasePort;
    private final PassengerNotificationPort passengerNotificationPort;
    private final IdempotencyStorePort idempotencyStorePort;
    private final MessageComposerPort messageComposerPort;

    private final EventReconciler eventReconciler = new EventReconciler();
    private final ConnectionImpactAnalyzer connectionImpactAnalyzer = new ConnectionImpactAnalyzer();
    private final PolicyEvaluatorEngine policyEvaluator = new PolicyEvaluatorEngine();
    private final OptionSelector optionSelector = new OptionSelector();
    private final PiiSanitizer piiSanitizer = new PiiSanitizer();
    private final NotificationValidator notificationValidator = new NotificationValidator();

    public DisruptionCompanionOrchestrator(TripContextPort tripContextPort,
                                           OperationalEventsPort operationalEventsPort,
                                           PolicyRulesPort policyRulesPort,
                                           EligibleOptionsPort eligibleOptionsPort,
                                           RebookingActionPort rebookingActionPort,
                                           HumanCasePort humanCasePort,
                                           PassengerNotificationPort passengerNotificationPort,
                                           IdempotencyStorePort idempotencyStorePort) {
                        this(tripContextPort, operationalEventsPort, policyRulesPort, eligibleOptionsPort,
                            rebookingActionPort, humanCasePort, passengerNotificationPort, idempotencyStorePort, null);
                        }

                        public DisruptionCompanionOrchestrator(TripContextPort tripContextPort,
                                           OperationalEventsPort operationalEventsPort,
                                           PolicyRulesPort policyRulesPort,
                                           EligibleOptionsPort eligibleOptionsPort,
                                           RebookingActionPort rebookingActionPort,
                                           HumanCasePort humanCasePort,
                                           PassengerNotificationPort passengerNotificationPort,
                                           IdempotencyStorePort idempotencyStorePort,
                                           MessageComposerPort messageComposerPort) {
        this.tripContextPort = tripContextPort;
        this.operationalEventsPort = operationalEventsPort;
        this.policyRulesPort = policyRulesPort;
        this.eligibleOptionsPort = eligibleOptionsPort;
        this.rebookingActionPort = rebookingActionPort;
        this.humanCasePort = humanCasePort;
        this.passengerNotificationPort = passengerNotificationPort;
        this.idempotencyStorePort = idempotencyStorePort;
        this.messageComposerPort = messageComposerPort != null ? messageComposerPort
            : (context, option, gate, rebooked) -> notificationValidator.safeTemplate(option, gate, rebooked);
    }

    public CompanionOutcome handleDisruption(String bookingId, boolean compensationRequested) {
        Optional<BookingContext> maybeContext = tripContextPort.getTripContext(bookingId);
        if (maybeContext.isEmpty()) {
            log.info("disruption result=no_action reason=context_not_found");
            return new NoActionNeeded();
        }

        BookingContext context = maybeContext.get();
        if (context.segments() == null || context.segments().isEmpty()
                || context.segments().stream().anyMatch(segment -> segment == null || segment.id() == null || segment.id().isBlank())
                || context.passengers() == null || context.passengers().isEmpty()
                || context.passengers().stream().anyMatch(passenger -> passenger == null)) {
            log.warn("disruption result=escalated reason=missing_segments_or_passengers");
            return escalate("Incomplete trip context", "Missing segments or passengers", "");
        }

        List<String> segmentIds = context.segments().stream().map(FlightSegment::id).toList();
        List<OperationalEvent> events = operationalEventsPort.getOperationalEvents(segmentIds);
        var degradedSources = operationalEventsPort.getDegradedSources();
        if (events == null || events.isEmpty() || degradedSources == null
                || events.stream().noneMatch(event -> event.source() != null && event.recordedAt() != null
                    && Set.of("OPS_CORE", "AIRPORT_FEED", "LEGACY_MIRROR").contains(event.source())
                    && !degradedSources.contains(event.source()))) {
            log.warn("disruption result=escalated reason=operational_data_unavailable");
            return escalate("Operational data unavailable", "No reliable operational events", "");
        }
        List<ConsolidatedSegmentState> states = eventReconciler.reconcile(events, degradedSources, context.segments());
        if (states.stream().anyMatch(state -> state.updatedDeparture() == null || state.updatedArrival() == null)) {
            log.warn("disruption result=escalated reason=missing_itinerary_times");
            return escalate("Incomplete trip context", "Missing itinerary times", "");
        }
        boolean missedConnection = connectionImpactAnalyzer.isMissedConnection(states);
        List<PolicyRule> rules = policyRulesPort.getPolicyRules("DELAY");
        Map<String, Boolean> effects = policyEvaluator.evaluate(
                states, context.passengers(), rules, List.of(), missedConnection, compensationRequested);
        String evidence = evidence(missedConnection, rules, effects);

        if (context._meta() != null && "PARTIAL".equalsIgnoreCase(context._meta().completeness())) {
            List<String> missing = context._meta().missingFields();
            boolean onlyPenaltyMissing = missing != null && !missing.isEmpty()
                    && missing.stream().allMatch(MISSING_PENALTY::equals);
            if (onlyPenaltyMissing && effects.containsKey(REBOOK_NO_FEE)) {
                log.warn("disruption context=partial missing_field=fare_conditions.change_penalty_amount blocking=false");
            } else {
                log.warn("disruption result=escalated reason=blocking_partial_context");
                return escalate("Incomplete trip context", evidence + "; blocking_partial_context=true", "");
            }
        }

        boolean requiresApproval = effects.values().stream().anyMatch(Boolean.TRUE::equals);
        if (!requiresApproval && !effects.containsKey(REBOOK_NO_FEE)) {
            log.info("disruption result=no_action reason=no_rebooking_entitlement");
            return new NoActionNeeded();
        }

        Optional<RebookingOption> selected = optionSelector.select(
                eligibleOptionsPort.getEligibleOptions(context), context.passengers().size());
        if (selected.isEmpty() || selected.get().optionId() == null || selected.get().optionId().isBlank()) {
            log.warn("disruption result=escalated reason=no_eligible_option");
            return escalate("No eligible rebooking options", evidence, "");
        }

        RebookingOption option = selected.get();
        String gate = states.stream().map(ConsolidatedSegmentState::newGate)
                .filter(value -> value != null && !value.isBlank()).findFirst().orElse(null);
        boolean rebooked = !requiresApproval;
        final String safeMessage;
        try {
            // Validar los hechos interpolados antes de cualquier acción externa.
            safeMessage = notificationValidator.safeTemplate(option, gate, rebooked);
        } catch (IllegalArgumentException ex) {
            log.error("disruption result=indeterminate reason=invalid_notification_facts");
            return new IndeterminateFailure("Notification facts failed validation");
        }

        if (requiresApproval) {
            EscalatedToHuman outcome = escalate("Requires Approval", evidence, option.optionId());
            if (!notifySafely(context, option, gate, false, safeMessage)) {
                return new IndeterminateFailure("Notification failed validation");
            }
            return outcome;
        }

        String key = idempotencyKey(bookingId, segmentIds, option);
        if (!idempotencyStorePort.tryBegin(key)) {
            if (idempotencyStorePort.getStatus(key) == IdempotencyStorePort.Status.COMPLETED) {
                log.info("rebooking result=already_completed");
                return new AutoRebooked(key);
            }
            log.warn("rebooking result=indeterminate reason=existing_claim");
            return new IndeterminateFailure("Rebooking already in progress or indeterminate");
        }
        log.info("rebooking action=claimed_key key_hash={}", key);

        boolean succeeded;
        try {
            succeeded = rebookingActionPort.createRebookingRequest(option, key);
        } catch (RuntimeException ex) {
            // La operación pudo completarse antes de la excepción; no reintentar a ciegas.
            succeeded = false;
        }
        if (!succeeded) {
            idempotencyStorePort.markIndeterminate(key);
            log.error("rebooking result=indeterminate reason=upstream_timeout");
            return escalate("503 UPSTREAM_TIMEOUT", evidence + "; status=INDETERMINATE_TIMEOUT", option.optionId());
        }

        idempotencyStorePort.markCompleted(key);
        log.info("rebooking result=completed");
        if (!notifySafely(context, option, gate, true, safeMessage)) {
            return new IndeterminateFailure("Notification failed validation");
        }
        return new AutoRebooked(key);
    }

    private EscalatedToHuman escalate(String reason, String evidence, String optionId) {
        humanCasePort.createHumanCase(reason, evidence, optionId);
        return new EscalatedToHuman(reason, evidence, optionId);
    }

    private boolean notifySafely(BookingContext context, RebookingOption option, String gate,
                                 boolean rebooked, String safeMessage) {
        String message;
        try {
            BookingContext sanitized = piiSanitizer.sanitize(context);
            log.info("pii_sanitized fields=names,document_id,email,phone destination=message_composer");
            message = messageComposerPort.compose(sanitized, option, gate, rebooked);
        } catch (RuntimeException ex) {
            log.warn("notification composer_result=failed fallback=static");
            message = safeMessage;
        }
        if (!notificationValidator.isValid(message, option, gate, rebooked)) {
            log.warn("notification composer_result=invalid fallback=static");
            message = safeMessage;
        }
        try {
            passengerNotificationPort.notifyPassenger(message);
            log.info("notification result=sent");
            return true;
        } catch (PassengerNotificationPort.UnvalidatedContentException ex) {
            log.error("notification result=rejected reason=unvalidated_content");
            return false;
        }
    }

    private String evidence(boolean missedConnection, List<PolicyRule> rules, Map<String, Boolean> effects) {
        List<String> ruleIds = rules.stream().map(PolicyRule::id).sorted().toList();
        return "missedConnection=" + missedConnection + "; providedRuleIds=" + ruleIds
                + "; applicableEffects=" + new TreeMap<>(effects);
    }

    private String idempotencyKey(String bookingId, List<String> segmentIds, RebookingOption option) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            updateDigest(digest, bookingId);
            digest.update(ByteBuffer.allocate(Integer.BYTES).putInt(segmentIds.size()).array());
            for (String segmentId : segmentIds) {
                updateDigest(digest, segmentId);
            }
            updateDigest(digest, option.optionId());
            updateDigest(digest, option.policyRef());
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    private void updateDigest(MessageDigest digest, String value) {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        digest.update(ByteBuffer.allocate(Integer.BYTES).putInt(bytes.length).array());
        digest.update(bytes);
    }
}
