package com.airline.companion.domain.model;

import java.util.List;
import java.util.Optional;

public record BookingContext(
    String bookingId,
    List<Passenger> passengers,
    List<FlightSegment> segments,
    FareCondition fareCondition,
    ContextMeta _meta
) {
    public record ContextMeta(
        String completeness,
        List<String> missingFields
    ) {}
    public record FareCondition(
        String code,
        boolean changeable,
        boolean refundable
    ) {}
}
