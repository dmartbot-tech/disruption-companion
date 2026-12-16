package com.airline.companion.domain.service;

import com.airline.companion.domain.model.RebookingOption;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Optional;

/** Selects the first option satisfying all automatic rebooking requirements. */
public class OptionSelector {

    private static final Logger log = LoggerFactory.getLogger(OptionSelector.class);

    public Optional<RebookingOption> select(List<RebookingOption> options, int passengerCount) {
        if (options == null || passengerCount <= 0) {
            log.info("option_selection result=none reason=invalid_input");
            return Optional.empty();
        }

        Optional<RebookingOption> selected = options.stream()
                .filter(option -> option != null
                        && "HIGH".equals(option.confidence())
                        && option.fareDifference() == 0
                        && option.seatsAvailable() >= passengerCount
                        && option.policyRef() != null && !option.policyRef().isBlank()
                        && !"REFUND".equalsIgnoreCase(
                                option.rebookingFlight() == null ? "" : option.rebookingFlight().trim()))
                .findFirst();
            for (RebookingOption option : options) {
                if (option != null) {
                log.info("option_checked selected={} seats_available={} fare_difference={} confidence={}",
                    selected.isPresent() && selected.get() == option, option.seatsAvailable(),
                    option.fareDifference(), option.confidence());
                }
            }
        log.info("option_selection result={} candidates={}", selected.isPresent() ? "selected" : "none",
                options.size());
        return selected;
    }
}