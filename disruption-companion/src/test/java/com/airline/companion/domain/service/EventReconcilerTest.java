package com.airline.companion.domain.service;

import com.airline.companion.domain.model.FlightSegment;
import com.airline.companion.domain.model.OperationalEvent;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class EventReconcilerTest {
    @Test
    void selectsFreshestAuthoritativeEventAndAnalyzesAllConnections() {
        var segments = List.of(
                segment("S1", "2026-09-15T23:30", "2026-09-16T02:00"),
                segment("S2", "2026-09-16T04:00", "2026-09-16T06:00"),
                segment("S3", "2026-09-16T06:40", "2026-09-16T08:00"));
        var events = List.of(
                delay("unknown", null, "2026-09-16T12:00Z", 999),
                delay("old", "OPS_CORE", "2026-09-15T10:00Z", 120),
                delay("new", "OPS_CORE", "2026-09-15T11:00Z", 60));

        var states = new EventReconciler().reconcile(events, Set.of(), segments);

        assertThat(states).extracting(state -> state.segmentId()).containsExactly("S1", "S2", "S3");
        assertThat(states.get(0).delayMinutes()).isEqualTo(60);
        assertThat(states.get(0).updatedDeparture()).isEqualTo(LocalDateTime.parse("2026-09-16T00:30"));
        assertThat(new ConnectionImpactAnalyzer().isMissedConnection(states)).isTrue();
    }

    private static FlightSegment segment(String id, String departure, String arrival) {
        return new FlightSegment(id, id, "A", "B", LocalDateTime.parse(departure),
                LocalDateTime.parse(arrival), Optional.empty());
    }

    private static OperationalEvent delay(String id, String source, String recordedAt, int minutes) {
        return new OperationalEvent(id, "S1", OperationalEvent.EventType.DELAY,
                ZonedDateTime.parse(recordedAt), source, Map.of("delay_minutes", minutes, "new_departure", "00:30"));
    }
}