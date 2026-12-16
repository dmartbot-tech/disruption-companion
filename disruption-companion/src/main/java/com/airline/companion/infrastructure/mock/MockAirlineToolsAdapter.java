package com.airline.companion.infrastructure.mock;

import com.airline.companion.application.ports.out.*;
import com.airline.companion.domain.model.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.Map; // added import

public class MockAirlineToolsAdapter implements TripContextPort, OperationalEventsPort, PolicyRulesPort, EligibleOptionsPort {

    @Override
    public Optional<BookingContext> getTripContext(String bookingId) {
        if ("ABC123".equals(bookingId)) {
            return Optional.of(new BookingContext(
                "ABC123",
                List.of(
                    new Passenger("P1", "María", "Silva", Passenger.PassengerType.ADULT, Optional.empty(), 
                        Optional.of("doc-123"), Optional.of("maria.silva@example.com"), Optional.of("123-456-7890"), Passenger.LoyaltyStatus.GOLD),
                    new Passenger("P2", "Tomás", "Silva", Passenger.PassengerType.CHILD, Optional.of(7),
                        Optional.empty(), Optional.empty(), Optional.empty(), Passenger.LoyaltyStatus.NONE)
                ),
                List.of(
                    new FlightSegment("S1", "LA500", "SCL", "LIM", 
                        LocalDateTime.of(2026, 9, 15, 14, 30), LocalDateTime.of(2026, 9, 15, 17, 55), Optional.empty()),
                    new FlightSegment("S2", "LA2410", "LIM", "MEX", 
                        LocalDateTime.of(2026, 9, 15, 19, 5), LocalDateTime.of(2026, 9, 15, 23, 40), Optional.empty())
                ),
                new BookingContext.FareCondition("LIGHT", true, false),
                new BookingContext.ContextMeta("PARTIAL", List.of("fare_conditions.change_penalty_amount"))
            ));
        }
        return Optional.empty();
    }

    @Override
    public List<OperationalEvent> getOperationalEvents(List<String> segmentIds) {
        return List.of(
            new OperationalEvent("E-1001", "S1", OperationalEvent.EventType.DELAY, ZonedDateTime.parse("2026-09-15T10:48:00Z"),
                "OPS_CORE", Map.of("new_departure", "17:10", "delay_minutes", 160)),
            new OperationalEvent("E-1007", "S1", OperationalEvent.EventType.GATE_CHANGE, ZonedDateTime.parse("2026-09-15T10:55:00Z"),
                "AIRPORT_FEED", Map.of("gate", "24")),
            new OperationalEvent("E-1012", "S1", OperationalEvent.EventType.STATUS, ZonedDateTime.parse("2026-09-15T09:30:00Z"),
                "LEGACY_MIRROR", Map.of("status", "ON_TIME")),
            new OperationalEvent("E-2003", "S2", OperationalEvent.EventType.STATUS, ZonedDateTime.parse("2026-09-15T10:48:00Z"),
                "OPS_CORE", Map.of("status", "SCHEDULED"))
        ).stream().filter(event -> segmentIds.contains(event.segmentId())).toList();
    }

    @Override
    public Set<String> getDegradedSources() {
        return Set.of("LEGACY_MIRROR");
    }

    @Override
    public List<PolicyRule> getPolicyRules(String disruptionType) {
        if ("DELAY".equals(disruptionType)) {
            return List.of(
                new PolicyRule("R1", "delay_minutes >= 180 -> REBOOK_NO_FEE", "REBOOK_NO_FEE", 180, false, false, LocalDate.of(2026, 3, 1), Set.of()),
                new PolicyRule("R2", "delay_minutes >= 240 AND international -> MEAL_VOUCHER", "MEAL_VOUCHER", 240, true, false, LocalDate.of(2026, 3, 1), Set.of()),
                new PolicyRule("R3", "missed_connection == true -> REBOOK_NO_FEE", "REBOOK_NO_FEE", 0, false, false, LocalDate.of(2026, 3, 1), Set.of()),
                new PolicyRule("R4", "compensation_requested == true -> CASH_COMPENSATION", "CASH_COMPENSATION", 0, false, true, LocalDate.of(2026, 3, 1), Set.of()),
                new PolicyRule("R5", "group_includes_minor == true -> PRIORITY_HANDLING", "PRIORITY_HANDLING", 0, false, true, LocalDate.of(2026, 3, 1), Set.of("R4"))
            );
        }
        return List.of();
    }
    
    @Override
    public List<RebookingOption> getEligibleOptions(BookingContext tripContext) {
        return List.of(
            new RebookingOption("01", "LA2412", LocalDateTime.of(2026, 9, 16, 8, 15), 0, 4, "POL-DELAY-2026-03", "HIGH"),
            new RebookingOption("02", "LA2450", LocalDateTime.of(2026, 9, 16, 11, 20), 180000, 1, "POL-DELAY-2026-03", "MEDIUM"),
            new RebookingOption("03", "REFUND", LocalDateTime.now(), 0, 0, "POL-DELAY-2026-03", "LOW")
        );
    }
}
