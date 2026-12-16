package com.airline.companion.domain.policy;

import com.airline.companion.domain.model.ConsolidatedSegmentState;
import com.airline.companion.domain.model.Passenger;
import com.airline.companion.domain.model.PolicyRule;
import com.airline.companion.domain.model.RebookingOption;

import java.util.List;

@FunctionalInterface
public interface PolicySpecification {
    boolean isSatisfiedBy(
        List<ConsolidatedSegmentState> segments,
        List<Passenger> passengers,
        PolicyRule rule,
        List<RebookingOption> options,
        boolean missedConnection,
        boolean compensationRequested
    );

    /** Evalúa con el carácter internacional del viaje, cuando está disponible. */
    default boolean isSatisfiedBy(
        List<ConsolidatedSegmentState> segments,
        List<Passenger> passengers,
        PolicyRule rule,
        List<RebookingOption> options,
        boolean missedConnection,
        boolean compensationRequested,
        boolean international
    ) {
        return isSatisfiedBy(segments, passengers, rule, options, missedConnection, compensationRequested);
    }
}
