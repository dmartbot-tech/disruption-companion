package com.airline.companion;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import ch.qos.logback.core.read.ListAppender;
import com.airline.companion.application.DisruptionCompanionOrchestrator;
import com.airline.companion.application.ports.out.EligibleOptionsPort;
import com.airline.companion.application.ports.out.HumanCasePort;
import com.airline.companion.application.ports.out.IdempotencyStorePort;
import com.airline.companion.application.ports.out.MessageComposerPort;
import com.airline.companion.application.ports.out.OperationalEventsPort;
import com.airline.companion.application.ports.out.PassengerNotificationPort;
import com.airline.companion.application.ports.out.PolicyRulesPort;
import com.airline.companion.application.ports.out.RebookingActionPort;
import com.airline.companion.application.ports.out.TripContextPort;
import com.airline.companion.domain.guardrail.NotificationValidator;
import com.airline.companion.domain.model.BookingContext;
import com.airline.companion.domain.model.OperationalEvent;
import com.airline.companion.domain.model.Passenger;
import com.airline.companion.domain.model.RebookingOption;
import com.airline.companion.domain.outcome.AutoRebooked;
import com.airline.companion.domain.outcome.CompanionOutcome;
import com.airline.companion.domain.outcome.EscalatedToHuman;
import com.airline.companion.infrastructure.mock.InMemoryIdempotencyStore;
import com.airline.companion.infrastructure.mock.MockAirlineToolsAdapter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DisruptionCompanionScenariosTest {

    private static final String BOOKING = "ABC123";
    private static final String POLICY = "POL-DELAY-2026-03";
    private static final String GATE = "24";

    private final MockAirlineToolsAdapter fixtures = new MockAirlineToolsAdapter();
    private final NotificationValidator notificationValidator = new NotificationValidator();

    private TripContextPort tripContext;
    private OperationalEventsPort events;
    private PolicyRulesPort policies;
    private EligibleOptionsPort options;
    private RebookingActionPort rebooking;
    private HumanCasePort humanCase;
    private PassengerNotificationPort notifications;
    private IdempotencyStorePort idempotency;
    private MessageComposerPort composer;
    private DisruptionCompanionOrchestrator orchestrator;
    private BookingContext baseContext;
    private List<OperationalEvent> baseEvents;
    private List<RebookingOption> baseOptions;
    private Logger rootLogger;
    private ListAppender<ILoggingEvent> logAppender;

    @BeforeEach
    void setUp() {
        tripContext = mock(TripContextPort.class);
        events = mock(OperationalEventsPort.class);
        policies = mock(PolicyRulesPort.class);
        options = mock(EligibleOptionsPort.class);
        rebooking = mock(RebookingActionPort.class);
        humanCase = mock(HumanCasePort.class);
        notifications = mock(PassengerNotificationPort.class);
        idempotency = spy(new InMemoryIdempotencyStore());
        composer = mock(MessageComposerPort.class);

        baseContext = fixtures.getTripContext(BOOKING).orElseThrow();
        baseEvents = fixtures.getOperationalEvents(List.of("S1", "S2"));
        baseOptions = fixtures.getEligibleOptions(baseContext);
        when(tripContext.getTripContext(BOOKING)).thenReturn(Optional.of(baseContext));
        when(events.getOperationalEvents(anyList())).thenReturn(baseEvents);
        when(events.getDegradedSources()).thenReturn(fixtures.getDegradedSources());
        when(policies.getPolicyRules("DELAY")).thenReturn(fixtures.getPolicyRules("DELAY"));
        when(options.getEligibleOptions(any())).thenReturn(baseOptions);
        when(rebooking.createRebookingRequest(any(), anyString())).thenReturn(true);
        when(composer.compose(any(), any(), any(), anyBoolean())).thenAnswer(invocation ->
                notificationValidator.safeTemplate(invocation.getArgument(1), invocation.getArgument(2),
                        invocation.getArgument(3)));

        rootLogger = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        logAppender = new ListAppender<>();
        logAppender.start();
        rootLogger.addAppender(logAppender);

        orchestrator = new DisruptionCompanionOrchestrator(tripContext, events, policies, options,
                rebooking, humanCase, notifications, idempotency, composer);
    }

    @AfterEach
    void tearDown() {
        if (rootLogger != null && logAppender != null) {
            rootLogger.detachAppender(logAppender);
            logAppender.stop();
        }
    }

    @Test
    void shouldEscalateToHumanWhenMinorInGroupDespiteEligibleNoFeeRebook() throws Exception {
        CompanionOutcome result = orchestrator.handleDisruption(BOOKING, false);

        assertThat(result).isInstanceOf(EscalatedToHuman.class);
        assertThat(((EscalatedToHuman) result).preferredOptionId()).isEqualTo("01");
        verify(rebooking, never()).createRebookingRequest(any(), anyString());
        verify(humanCase).createHumanCase(anyString(), anyString(), eq("01"));
        assertValidNotification(false);

        // Check the actual reconciler and policy audit trail, not just the final outcome.
        assertThat(logMessages()).anyMatch(message -> message.contains("E-1012")
                && message.contains("LEGACY_MIRROR") && message.contains("discarded"));
        assertThat(logMessages()).anyMatch(message -> message.contains("E-1001")
                && message.contains("OPS_CORE") && message.contains("selected"));
        assertThat(logMessages()).anyMatch(message -> message.contains("missed_connection=true"));
        assertThat(logMessages()).anyMatch(message -> message.contains("id=R3") && message.contains("match=true"));
        assertThat(logMessages()).anyMatch(message -> message.contains("id=R5") && message.contains("match=true")
                && message.contains("requires_human_approval=true"));
    }

    @Test
    void shouldAutoRebookWhenAllPassengersAreAdultsAndNoHumanRuleTriggered() throws Exception {
        useAdults(1);

        CompanionOutcome result = orchestrator.handleDisruption(BOOKING, false);

        assertThat(result).isInstanceOf(AutoRebooked.class);
        ArgumentCaptor<RebookingOption> option = ArgumentCaptor.forClass(RebookingOption.class);
        ArgumentCaptor<String> key = ArgumentCaptor.forClass(String.class);
        verify(rebooking).createRebookingRequest(option.capture(), key.capture());
        assertThat(option.getValue()).isEqualTo(baseOptions.get(0));
        assertThat(key.getValue()).isNotBlank();
        verify(idempotency).tryBegin(key.getValue());
        verify(idempotency).markCompleted(key.getValue());
        assertThat(idempotency.getStatus(key.getValue())).isEqualTo(IdempotencyStorePort.Status.COMPLETED);
        verify(humanCase, never()).createHumanCase(anyString(), anyString(), any());
        assertValidNotification(true);
    }

    @Test
    void shouldHandleUpstreamTimeout503WithoutDuplicateRetryAndEscalate() {
        useAdults(1);
        when(rebooking.createRebookingRequest(any(), anyString())).thenReturn(false);

        CompanionOutcome first = orchestrator.handleDisruption(BOOKING, false);
        ArgumentCaptor<String> key = ArgumentCaptor.forClass(String.class);
        verify(rebooking).createRebookingRequest(eq(baseOptions.get(0)), key.capture());
        assertThat(first).isInstanceOf(EscalatedToHuman.class);
        verify(idempotency).tryBegin(key.getValue());
        verify(idempotency).markIndeterminate(key.getValue());
        assertThat(idempotency.getStatus(key.getValue()))
                .isEqualTo(IdempotencyStorePort.Status.INDETERMINATE_TIMEOUT);
        verify(idempotency, never()).markCompleted(key.getValue());
        verify(humanCase, atLeastOnce()).createHumanCase(anyString(), anyString(), any());

        CompanionOutcome second = orchestrator.handleDisruption(BOOKING, false);

        assertThat(second).isNotInstanceOf(AutoRebooked.class);
        verify(rebooking).createRebookingRequest(any(), anyString());
        assertThat(idempotency.getStatus(key.getValue()))
                .isEqualTo(IdempotencyStorePort.Status.INDETERMINATE_TIMEOUT);
    }

    @Test
    void shouldRejectNotificationIfPolicyRefIsMissingAndUseSafeFallback() throws Exception {
        useAdults(1);
        String invalidMessage = "Your flight was rebooked. Gate: 24.";
        doReturn(invalidMessage).when(composer).compose(any(), any(), any(), anyBoolean());

        CompanionOutcome result = orchestrator.handleDisruption(BOOKING, false);

        assertThat(result).isInstanceOf(AutoRebooked.class);
        verify(composer).compose(any(), eq(baseOptions.get(0)), eq(GATE), eq(true));
        String sent = assertValidNotification(true);
        assertThat(sent).isNotEqualTo(invalidMessage);
    }

    @Test
    void shouldMaskPiiBeforeCallingAiOrWritingLogs() throws Exception {
        useAdults(1);
        Passenger original = baseContext.passengers().get(0);
        assertThat(original.documentId()).isPresent();
        assertThat(original.email()).isPresent();
        assertThat(original.phone()).isPresent();

        CompanionOutcome result = orchestrator.handleDisruption(BOOKING, false);

        assertThat(result).isInstanceOf(AutoRebooked.class);
        ArgumentCaptor<BookingContext> context = ArgumentCaptor.forClass(BookingContext.class);
        verify(composer).compose(context.capture(), eq(baseOptions.get(0)), eq(GATE), eq(true));
        Passenger sanitized = context.getValue().passengers().get(0);
        assertThat(sanitized.documentId()).isPresent();
        assertThat(sanitized.email()).isPresent();
        assertThat(sanitized.phone()).isPresent();
        assertThat(sanitized.documentId()).isNotEqualTo(original.documentId());
        assertThat(sanitized.email()).isNotEqualTo(original.email());
        assertThat(sanitized.phone()).isNotEqualTo(original.phone());
        String payload = context.getValue().toString();
        assertThat(logAppender.list).isNotEmpty();
        String capturedLogs = String.join("\n", logMessages());
        for (String secret : List.of(original.documentId().orElseThrow(), original.email().orElseThrow(),
                original.phone().orElseThrow())) {
            assertThat(payload).doesNotContain(secret);
            assertThat(capturedLogs).doesNotContain(secret);
        }
        assertValidNotification(true);
    }

    @Test
    void shouldRejectOptionsWithInsufficientSeatsOrLowConfidence() {
        useAdults(2);
        LocalDateTime departure = baseOptions.get(0).departureTime();
        when(options.getEligibleOptions(any())).thenReturn(List.of(
                new RebookingOption("few-seats", "LA2412", departure, 0, 1, POLICY, "HIGH"),
                new RebookingOption("low-confidence", "LA2413", departure, 0, 4, POLICY, "LOW")));

        CompanionOutcome result = orchestrator.handleDisruption(BOOKING, false);

        assertThat(result).isInstanceOf(EscalatedToHuman.class);
        verify(rebooking, never()).createRebookingRequest(any(), anyString());
        verify(humanCase).createHumanCase(anyString(), anyString(), any());
    }

    @Test
    void shouldEscalateWhenCashCompensationIsRequested() {
        useAdults(1);
        List<OperationalEvent> delayedEvents = new ArrayList<>(baseEvents);
        OperationalEvent delay = delayedEvents.get(0);
        delayedEvents.set(0, new OperationalEvent(delay.id(), delay.segmentId(), delay.type(),
                delay.recordedAt(), delay.source(), Map.of("new_departure", "17:30", "delay_minutes", 180)));
        when(events.getOperationalEvents(anyList())).thenReturn(delayedEvents);

        CompanionOutcome result = orchestrator.handleDisruption(BOOKING, true);

        assertThat(result).isInstanceOf(EscalatedToHuman.class);
        verify(rebooking, never()).createRebookingRequest(any(), anyString());
        verify(humanCase).createHumanCase(anyString(), anyString(), eq("01"));
        assertThat(logMessages()).anyMatch(message -> message.contains("id=R1") && message.contains("match=true"));
        assertThat(logMessages()).anyMatch(message -> message.contains("id=R4") && message.contains("match=true")
                && message.contains("requires_human_approval=true"));
    }

    @Test
    void shouldContinueNormallyWhenPartialContextMissingFieldIsNotBlocking() throws Exception {
        useAdults(1);
        assertThat(baseContext._meta().completeness()).isEqualTo("PARTIAL");
        assertThat(baseContext._meta().missingFields()).contains("fare_conditions.change_penalty_amount");

        CompanionOutcome result = orchestrator.handleDisruption(BOOKING, false);

        assertThat(result).isInstanceOf(AutoRebooked.class);
        verify(rebooking).createRebookingRequest(eq(baseOptions.get(0)), anyString());
        verify(humanCase, never()).createHumanCase(anyString(), anyString(), any());
        assertThat(logAppender.list).anySatisfy(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.WARN);
            assertThat(event.getFormattedMessage()).containsIgnoringCase("partial")
                    .contains("fare_conditions.change_penalty_amount");
        });
        assertValidNotification(true);
    }

    private void useAdults(int count) {
        Passenger adult = baseContext.passengers().get(0);
        List<Passenger> passengers = new ArrayList<>(List.of(adult));
        if (count == 2) {
            passengers.add(new Passenger("P2", "Alex", "Example", Passenger.PassengerType.ADULT,
                    Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Passenger.LoyaltyStatus.NONE));
        }
        BookingContext context = new BookingContext(baseContext.bookingId(), passengers, baseContext.segments(),
                baseContext.fareCondition(), baseContext._meta());
        when(tripContext.getTripContext(BOOKING)).thenReturn(Optional.of(context));
    }

    private String assertValidNotification(boolean rebooked) throws Exception {
        ArgumentCaptor<String> message = ArgumentCaptor.forClass(String.class);
        verify(notifications).notifyPassenger(message.capture());
        assertThat(message.getValue()).contains(POLICY, GATE);
        assertThat(notificationValidator.isValid(message.getValue(), baseOptions.get(0), GATE, rebooked)).isTrue();
        return message.getValue();
    }

    private List<String> logMessages() {
        return logAppender.list.stream().map(event -> event.getFormattedMessage() + " "
                + event.getMDCPropertyMap() + " "
                + (event.getThrowableProxy() == null ? "" : ThrowableProxyUtil.asString(event.getThrowableProxy())))
                .toList();
    }
}