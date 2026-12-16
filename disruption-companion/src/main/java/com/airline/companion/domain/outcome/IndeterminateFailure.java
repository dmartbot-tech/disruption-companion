package com.airline.companion.domain.outcome;

public final class IndeterminateFailure implements CompanionOutcome {
  private final String reason;
  public IndeterminateFailure(String reason) {
    this.reason = reason;
  }
  public String reason() {
    return reason;
  }
}