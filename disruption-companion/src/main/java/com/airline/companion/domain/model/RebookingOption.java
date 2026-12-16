package com.airline.companion.domain.model;

import java.time.LocalDateTime;

public record RebookingOption(
    String optionId,
    String rebookingFlight,
    LocalDateTime departureTime,
    int fareDifference,
    int seatsAvailable,
    String policyRef,
    String confidence
) {}
