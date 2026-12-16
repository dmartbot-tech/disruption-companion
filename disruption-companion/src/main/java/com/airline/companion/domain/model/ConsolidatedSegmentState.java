package com.airline.companion.domain.model;

import java.time.LocalDateTime;

public record ConsolidatedSegmentState(
    String segmentId,
    String flightNumber,
    LocalDateTime updatedDeparture,
    LocalDateTime updatedArrival,
    boolean gateChanged,
    String newGate,
    int delayMinutes
) {}
