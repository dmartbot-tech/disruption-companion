package com.airline.companion.domain.policy.rules;

import com.airline.companion.domain.model.ConsolidatedSegmentState;
import com.airline.companion.domain.model.Passenger;
import com.airline.companion.domain.model.PolicyRule;
import com.airline.companion.domain.model.RebookingOption;
import com.airline.companion.domain.policy.PolicySpecification;

import java.util.List;

public class MinorInGroupRule implements PolicySpecification {
    @Override
    public boolean isSatisfiedBy(
            List<ConsolidatedSegmentState> segments,
            List<Passenger> passengers,
            PolicyRule rule,
            List<RebookingOption> options,
            boolean missedConnection,
            boolean compensationRequested) {
        return passengers.stream().anyMatch(p -> p.type() == Passenger.PassengerType.CHILD
            || p.type() == Passenger.PassengerType.INFANT
            || p.age().filter(age -> age >= 0 && age < 18).isPresent());
    }
}
