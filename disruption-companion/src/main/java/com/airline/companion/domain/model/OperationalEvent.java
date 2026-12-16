package com.airline.companion.domain.model;

import java.time.ZonedDateTime;
import java.util.Map;
import java.util.Optional;

public record OperationalEvent(
    String id,
    String segmentId,
    EventType type,
    ZonedDateTime recordedAt,
    String source,
    Map<String, Object> details
) {
    public enum EventType {
        DELAY,
        GATE_CHANGE,
        STATUS,
        OTHER
    }
}
