package com.airline.companion.domain.model;

import java.time.LocalDateTime;
import java.util.Optional;

public record FlightSegment(
    String id,
    String flightNumber,
    String departureAirport,
    String arrivalAirport,
    LocalDateTime scheduledDeparture,
    LocalDateTime scheduledArrival,
    Optional<String> operatedBy
) {}
