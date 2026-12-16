
package com.airline.companion.domain.outcome;

public sealed interface CompanionOutcome permits AutoRebooked, EscalatedToHuman, NoActionNeeded, IndeterminateFailure {}
