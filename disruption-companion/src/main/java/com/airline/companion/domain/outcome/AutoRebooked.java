package com.airline.companion.domain.outcome;

public final class AutoRebooked implements CompanionOutcome {
  private final String idempotencyKey;
  public AutoRebooked(String idempotencyKey) {
    this.idempotencyKey = idempotencyKey;
  }
  public String idempotencyKey() {
    return idempotencyKey;
  }
}