package com.airline.companion;

import com.airline.companion.application.DisruptionCompanionOrchestrator;
import com.airline.companion.application.ports.out.*;
import com.airline.companion.domain.model.*;
import com.airline.companion.domain.outcome.*;
import com.airline.companion.domain.policy.PolicyEvaluatorEngine;
import com.airline.companion.domain.service.EventReconciler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class DisruptionCompanionTest {

    @Mock TripContextPort tripContextPort;
    @Mock OperationalEventsPort operationalEventsPort;
    @Mock PolicyRulesPort policyRulesPort;
    @Mock EligibleOptionsPort eligibleOptionsPort;
    @Mock RebookingActionPort rebookingActionPort;
    @Mock HumanCasePort humanCasePort;
    @Mock PassengerNotificationPort passengerNotificationPort;
    @Mock IdempotencyStorePort idempotencyStorePort;

    @InjectMocks
    DisruptionCompanionOrchestrator orchestrator;

    private BookingContext abc123Context;
    private List<OperationalEvent> abc123Events;
    private List<PolicyRule> delayPolicyRules;
    private List<RebookingOption> eligibleOptionsABC123;

    @BeforeEach
    public void setup() {
        Passenger adult = new Passenger("P1", "Maria", "Silva", Passenger.PassengerType.ADULT,
                Optional.empty(), Optional.of("doc-123"), Optional.of("maria.silva@example.com"), Optional.of("123-456-7890"), Passenger.LoyaltyStatus.GOLD);
        Passenger child = new Passenger("P2", "Tomas", "Silva", Passenger.PassengerType.CHILD,
                Optional.of(7), Optional.empty(), Optional.empty(), Optional.empty(), Passenger.LoyaltyStatus.NONE);

        FlightSegment s1 = new FlightSegment("S1", "LA500", "SCL", "LIM",
                java.time.LocalDateTime.parse("2026-09-15T14:30:00"), java.time.LocalDateTime.parse("2026-09-15T17:55:00"), Optional.empty());
        FlightSegment s2 = new FlightSegment("S2", "LA2410", "LIM", "MEX",
                java.time.LocalDateTime.parse("2026-09-15T19:05:00"), java.time.LocalDateTime.parse("2026-09-15T23:40:00"), Optional.empty());

        abc123Context = new BookingContext("ABC123",
                List.of(adult, child),
                List.of(s1, s2),
                new BookingContext.FareCondition("LIGHT", true, false),
                new BookingContext.ContextMeta("PARTIAL", List.of("fare_conditions.change_penalty_amount"))
        );

        abc123Events = List.of(
                new OperationalEvent("E-1001", "S1", OperationalEvent.EventType.DELAY,
                        java.time.ZonedDateTime.parse("2026-09-15T10:48:00Z"),
                        "OPS_CORE",
                        java.util.Map.of("new_departure", "17:10", "delay_minutes", 160)
                ),
                new OperationalEvent("E-1007", "S1", OperationalEvent.EventType.GATE_CHANGE,
                        java.time.ZonedDateTime.parse("2026-09-15T10:55:00Z"),
                        "AIRPORT_FEED",
                        java.util.Map.of("gate", "24")
                ),
                new OperationalEvent("E-1012", "S1", OperationalEvent.EventType.STATUS,
                        java.time.ZonedDateTime.parse("2026-09-15T09:30:00Z"),
                        "LEGACY_MIRROR",
                        java.util.Map.of("status", "ON_TIME")
                )
        );

        delayPolicyRules = List.of(
                new PolicyRule("R1", "delay_minutes >= 180 -> REBOOK_NO_FEE", "REBOOK_NO_FEE", 180, false, false, java.time.LocalDate.of(2026, 3, 1), java.util.Set.of()),
                new PolicyRule("R3", "missed_connection == true -> REBOOK_NO_FEE", "REBOOK_NO_FEE", 0, false, false, java.time.LocalDate.of(2026, 3, 1), java.util.Set.of()),
                new PolicyRule("R5", "group_includes_minor == true -> PRIORITY_HANDLING", "PRIORITY_HANDLING", 0, false, true, java.time.LocalDate.of(2026, 3, 1), java.util.Set.of("R4"))
        );

        eligibleOptionsABC123 = List.of(
                new RebookingOption("01", "LA2412", java.time.LocalDateTime.parse("2026-09-16T08:15:00"), 0, 4, "POL-DELAY-2026-03", "HIGH"),
                new RebookingOption("02", "LA2450", java.time.LocalDateTime.parse("2026-09-16T11:20:00"), 180000, 1, "POL-DELAY-2026-03", "MEDIUM"),
                new RebookingOption("03", "REFUND", java.time.LocalDateTime.now(), 0, 0, "POL-DELAY-2026-03", "LOW")
        );
    }

    // Test 1
    @Test
    void shouldEscalateToHumanWhenMinorInGroupDespiteEligibleNoFeeRebook() throws Exception {
        when(tripContextPort.getTripContext("ABC123")).thenReturn(Optional.of(abc123Context));
        when(operationalEventsPort.getOperationalEvents(anyList())).thenReturn(abc123Events);
        when(operationalEventsPort.getDegradedSources()).thenReturn(Set.of("LEGACY_MIRROR"));
        when(policyRulesPort.getPolicyRules("DELAY")).thenReturn(delayPolicyRules);
        when(eligibleOptionsPort.getEligibleOptions(any())).thenReturn(eligibleOptionsABC123);

        CompanionOutcome result = orchestrator.handleDisruption("ABC123", false);

        ArgumentCaptor<String> reason = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> evidence = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> optionId = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> message = ArgumentCaptor.forClass(String.class);
        verify(humanCasePort, times(1)).createHumanCase(reason.capture(), evidence.capture(), optionId.capture());
        verify(rebookingActionPort, never()).createRebookingRequest(any(), any());
        verify(passengerNotificationPort, times(1)).notifyPassenger(message.capture());

        assertThat(result).isInstanceOf(EscalatedToHuman.class);
        EscalatedToHuman outcome = (EscalatedToHuman) result;
        assertThat(outcome.preferredOptionId()).isEqualTo("01");
        assertThat(reason.getValue()).isEqualTo("Requires Approval");
        assertThat(optionId.getValue()).isEqualTo("01");
        assertThat(message.getValue()).contains("POL-DELAY-2026-03");

        System.out.printf("Resultado: %s, opción: %s%n", result.getClass().getSimpleName(), outcome.preferredOptionId());
        System.out.printf("Caso humano (mock): motivo=%s, evidencia=%s, opción=%s%n",
                reason.getValue(), evidence.getValue(), optionId.getValue());
        System.out.println("Rebooking automático: no solicitado");
        System.out.println("Notificación (mock): " + message.getValue());
    }

    @Test
    void shouldResolveDepartureTimeUsingScheduledDateAcrossMidnight() {
        FlightSegment segment = new FlightSegment("S1", "LA500", "SCL", "LIM",
                java.time.LocalDateTime.parse("2026-09-15T23:30:00"),
                java.time.LocalDateTime.parse("2026-09-16T02:00:00"), Optional.empty());
        OperationalEvent delay = new OperationalEvent("E1", "S1", OperationalEvent.EventType.DELAY,
                java.time.ZonedDateTime.parse("2026-09-15T10:48:00Z"), "OPS_CORE",
                java.util.Map.of("new_departure", "00:30", "delay_minutes", 60));

        var states = new EventReconciler().reconcile(List.of(delay), Set.of(), List.of(segment));

        assertThat(states).singleElement().satisfies(state ->
                assertThat(state.updatedDeparture()).isEqualTo(java.time.LocalDateTime.parse("2026-09-16T00:30:00")));
        System.out.println("Estado reconciliado: " + states.get(0));
    }

    @Test
        void shouldApplyMinorAndCompensationRulesIndependently() {
        PolicyRule current = new PolicyRule("R5", "minor", "PRIORITY_HANDLING", 0, false, true,
                java.time.LocalDate.now().minusDays(1), Set.of("R4"));
        PolicyRule old = new PolicyRule("R4", "compensation", "CASH_COMPENSATION", 0, false, false,
                java.time.LocalDate.now().minusDays(2), Set.of());

        var effects = new PolicyEvaluatorEngine().evaluate(List.of(), abc123Context.passengers(),
                List.of(current, old), List.of(), false, true);

        assertThat(effects).containsEntry("PRIORITY_HANDLING", true).containsEntry("CASH_COMPENSATION", false);
        System.out.println("Efectos de políticas: " + effects);
    }
}
