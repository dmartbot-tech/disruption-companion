package com.airline.companion.domain.model;

import java.time.LocalDate;
import java.util.Set;

public record PolicyRule(
    String id,
    String description,
    String effect,
    int delayMinutesThreshold,
    boolean internationalOnly,
    boolean requiresHumanApproval,
    LocalDate effectiveFrom,
    Set<String> supersededVersions
) {}
