package com.airline.companion.domain.policy.rules;

import com.airline.companion.domain.model.ConsolidatedSegmentState;
import com.airline.companion.domain.model.Passenger;
import com.airline.companion.domain.model.PolicyRule;
import com.airline.companion.domain.model.RebookingOption;
import com.airline.companion.domain.policy.PolicySpecification;

import java.util.List;

public class MealVoucherRule implements PolicySpecification {
    @Override
    public boolean isSatisfiedBy(
        List<ConsolidatedSegmentState> segments,
        List<Passenger> passengers,
        PolicyRule rule,
        List<RebookingOption> options,
        boolean missedConnection,
        boolean compensationRequested
    ) {
        // Sin información de internacionalidad no se presume que el viaje lo sea.
        return isSatisfiedBy(segments, passengers, rule, options, missedConnection, compensationRequested, false);
    }

    @Override
    public boolean isSatisfiedBy(
        List<ConsolidatedSegmentState> segments,
        List<Passenger> passengers,
        PolicyRule rule,
        List<RebookingOption> options,
        boolean missedConnection,
        boolean compensationRequested,
        boolean international
    ) {
        return (!rule.internationalOnly() || international)
               && segments.stream().anyMatch(s -> s.delayMinutes() >= rule.delayMinutesThreshold());
    }
}
