package com.airline.companion.domain.policy;

import com.airline.companion.domain.model.ConsolidatedSegmentState;
import com.airline.companion.domain.model.Passenger;
import com.airline.companion.domain.model.PolicyRule;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class PolicyEvaluatorEngineTest {
    private final PolicyEvaluatorEngine engine = new PolicyEvaluatorEngine();
    private final LocalDate today = LocalDate.now();

    private PolicyRule rule(String id, String effect, int threshold, boolean internationalOnly,
                            boolean approval, LocalDate from, String... supersedes) {
        return new PolicyRule(id, id, effect, threshold, internationalOnly, approval, from, Set.of(supersedes));
    }

    private Passenger passenger(Passenger.PassengerType type, Integer age) {
        return new Passenger("id", "name", "surname", type, Optional.ofNullable(age),
                Optional.empty(), Optional.empty(), Optional.empty(), Passenger.LoyaltyStatus.NONE);
    }

    private ConsolidatedSegmentState segment(int delay) {
        return new ConsolidatedSegmentState("s", "flight", null, null, false, null, delay);
    }

    @Test
    void compensationAndMinorAreIndependentEvenWhenR5ReferencesR4() {
        var r4 = rule("R4", "CASH_COMPENSATION", 0, false, true, today.minusDays(2));
        var r5 = rule("R5", "PRIORITY_HANDLING", 0, false, true, today.minusDays(1), "R4");
        assertThat(engine.evaluate(List.of(), List.of(passenger(Passenger.PassengerType.CHILD, 7)),
                List.of(r5, r4), List.of(), false, true))
                .containsExactlyInAnyOrderEntriesOf(Map.of("CASH_COMPENSATION", true, "PRIORITY_HANDLING", true));
        assertThat(engine.evaluate(List.of(), List.of(), List.of(r5, r4), List.of(), false, true))
                .containsExactlyEntriesOf(Map.of("CASH_COMPENSATION", true));
    }

    @Test
    void approvalIsAnOutputNotAConditionOfCompensationOrMinorMatch() {
        var r4 = rule("R4", "CASH_COMPENSATION", 0, false, false, today);
        var r5 = rule("R5", "PRIORITY_HANDLING", 0, false, false, today);
        assertThat(engine.evaluate(List.of(), List.of(passenger(Passenger.PassengerType.INFANT, null)),
                List.of(r4, r5), List.of(), false, true))
                .containsExactlyInAnyOrderEntriesOf(Map.of("CASH_COMPENSATION", false, "PRIORITY_HANDLING", false));
        assertThat(engine.evaluate(List.of(), List.of(passenger(Passenger.PassengerType.ADULT, 17)),
                List.of(r5), List.of(), false, false)).containsEntry("PRIORITY_HANDLING", false);
        assertThat(engine.evaluate(List.of(), List.of(passenger(Passenger.PassengerType.ADULT, 18)),
                List.of(r4, r5), List.of(), false, false)).isEmpty();
    }

    @Test
    void evaluatesThresholdsInternationalityAndMissedConnections() {
        var r1 = rule("R1", "REBOOK_NO_FEE", 180, false, false, today);
        var r2 = rule("R2", "MEAL_VOUCHER", 240, true, false, today);
        var r3 = rule("R3", "REBOOK_NO_FEE", 0, false, true, today);
        var rules = List.of(r1, r2, r3);
        assertThat(engine.evaluate(List.of(segment(179)), List.of(), rules, List.of(), false, false)).isEmpty();
        assertThat(engine.evaluate(List.of(segment(180)), List.of(), rules, List.of(), false, false))
                .containsExactlyEntriesOf(Map.of("REBOOK_NO_FEE", false));
        assertThat(engine.evaluate(List.of(segment(240)), List.of(), rules, List.of(), true, false))
                .containsExactlyEntriesOf(Map.of("REBOOK_NO_FEE", true));
        assertThat(engine.evaluate(List.of(segment(240)), List.of(), rules, List.of(), true, false, true))
                .containsExactlyInAnyOrderEntriesOf(Map.of("REBOOK_NO_FEE", true, "MEAL_VOUCHER", false));
        assertThat(engine.evaluate(List.of(segment(240)), List.of(), List.of(r3, r1), List.of(), true, false))
                .containsEntry("REBOOK_NO_FEE", true);
        var customized = rule("R2", "MEAL_VOUCHER", 300, false, false, today);
        assertThat(engine.evaluate(List.of(segment(299)), List.of(), List.of(customized), List.of(), false, false)).isEmpty();
        assertThat(engine.evaluate(List.of(segment(300)), List.of(), List.of(customized), List.of(), false, false))
                .containsEntry("MEAL_VOUCHER", false);
    }

    @Test
    void onlyCurrentSameEffectReplacementSuppressesAnOlderRule() {
        var old = rule("R1", "REBOOK_NO_FEE", 180, false, true, today.minusDays(2));
        var replacement = rule("R1", "REBOOK_NO_FEE", 180, false, false, today.minusDays(1), "R1");
        var future = rule("R1", "REBOOK_NO_FEE", 180, false, false, today.plusDays(1), "R1");
        assertThat(engine.evaluate(List.of(segment(180)), List.of(), List.of(old, future), List.of(), false, false))
                .containsEntry("REBOOK_NO_FEE", true);
        assertThat(engine.evaluate(List.of(segment(180)), List.of(), List.of(old, replacement), List.of(), true, false))
                .containsEntry("REBOOK_NO_FEE", false);
        var distinct = rule("R3", "REBOOK_NO_FEE", 0, false, false, today, "R1");
        assertThat(engine.evaluate(List.of(segment(180)), List.of(), List.of(old, distinct), List.of(), true, false))
                .containsEntry("REBOOK_NO_FEE", true);
    }
}