package com.airline.companion.domain.outcome;

public final class EscalatedToHuman implements CompanionOutcome {
  private final String reason;
  private final String evidence;
  private final String preferredOptionId;
  public EscalatedToHuman(String reason, String evidence, String preferredOptionId) {
    this.reason = reason;
    this.evidence = evidence;
    this.preferredOptionId = preferredOptionId;
  }
  public String reason() {
    return reason;
  }
  public String evidence() {
    return evidence;
  }
  public String preferredOptionId() {
    return preferredOptionId;
  }
}