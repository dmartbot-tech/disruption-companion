package com.airline.companion.domain.model;

import java.util.Optional;

public record Passenger(
    String id,
    String firstName,
    String lastName,
    PassengerType type,
    Optional<Integer> age,
    Optional<String> documentId,
    Optional<String> email,
    Optional<String> phone,
    LoyaltyStatus loyaltyStatus
) {
    public enum PassengerType { ADULT, CHILD, INFANT }
    public enum LoyaltyStatus { NONE, SILVER, GOLD, PLATINUM }
}
