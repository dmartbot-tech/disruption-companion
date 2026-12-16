package com.airline.companion.domain.policy;

import com.airline.companion.domain.model.*;
import com.airline.companion.domain.policy.rules.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalDate;
import java.util.*;

public class PolicyEvaluatorEngine {

    private static final Logger log = LoggerFactory.getLogger(PolicyEvaluatorEngine.class);

    private final Map<String, PolicySpecification> ruleImplementations;

    public PolicyEvaluatorEngine() {
        this.ruleImplementations = Map.of(
            "R1", new DelayOver180Rule(),
            "R2", new MealVoucherRule(),
            "R3", new MissedConnectionRule(),
            "R4", new CashCompensationRule(),
            "R5", new MinorInGroupRule()
        );
    }

    /**
     * Evalúa todas las reglas vigentes y devuelve mapa con efecto y flag de si requiere aprobación humana.
     */
    public Map<String, Boolean> evaluate(
            List<ConsolidatedSegmentState> segments,
            List<Passenger> passengers,
            List<PolicyRule> rules,
            List<RebookingOption> options,
            boolean missedConnection,
            boolean compensationRequested) {

        // La API original no proporciona internacionalidad; no se presupone.
        return evaluateInternal(segments, passengers, rules, options, missedConnection, compensationRequested, null);
    }

    /** Evalúa con el carácter internacional del viaje proporcionado por el llamador. */
    public Map<String, Boolean> evaluate(
            List<ConsolidatedSegmentState> segments,
            List<Passenger> passengers,
            List<PolicyRule> rules,
            List<RebookingOption> options,
            boolean missedConnection,
            boolean compensationRequested,
            boolean international) {
            return evaluateInternal(segments, passengers, rules, options, missedConnection, compensationRequested, international);
            }

            private Map<String, Boolean> evaluateInternal(
                List<ConsolidatedSegmentState> segments,
                List<Passenger> passengers,
                List<PolicyRule> rules,
                List<RebookingOption> options,
                boolean missedConnection,
                boolean compensationRequested,
                Boolean international) {

        Map<String, Boolean> effects = new HashMap<>();
        LocalDate today = LocalDate.now();

        for (PolicyRule rule : rules) {
            String skippedReason = null;
            PolicySpecification spec = ruleImplementations.get(rule.id());
            if (rule.effectiveFrom().isAfter(today)) {
                skippedReason = "not_yet_effective";
            } else if (isSuperseded(rule, rules, today)) {
                skippedReason = "superseded";
            } else if (spec == null) {
                skippedReason = "unknown_rule";
            } else if (rule.internationalOnly() && international == null) {
                skippedReason = "international_unknown";
            }

            if (skippedReason != null) {
                log.info("policy_rule id={} effect={} effective_from={} match=false requires_human_approval={} status={}",
                    rule.id(), rule.effect(), rule.effectiveFrom(), rule.requiresHumanApproval(), skippedReason);
                continue;
            }

                boolean match = (!rule.internationalOnly() || Boolean.TRUE.equals(international))
                    && spec.isSatisfiedBy(segments, passengers, rule, options,
                        missedConnection, compensationRequested, Boolean.TRUE.equals(international));
                log.info("policy_rule id={} effect={} effective_from={} match={} requires_human_approval={} status=evaluated",
                    rule.id(), rule.effect(), rule.effectiveFrom(), match, rule.requiresHumanApproval());
            if (match) {
                effects.merge(rule.effect(), rule.requiresHumanApproval(), Boolean::logicalOr);
            }
        }

        return effects;
    }

    private boolean isSuperseded(PolicyRule rule, List<PolicyRule> rules, LocalDate today) {
        // No hay identificador de versión: solo podemos reconocer una versión
        // anterior del mismo id y efecto. Reglas distintas pueden coexistir.
        return rules.stream().anyMatch(replacement -> replacement != rule
                && !replacement.effectiveFrom().isAfter(today)
            && replacement.effectiveFrom().isAfter(rule.effectiveFrom())
            && replacement.id().equals(rule.id())
                && Objects.equals(replacement.effect(), rule.effect())
                && replacement.supersededVersions().contains(rule.id()));
    }
}
