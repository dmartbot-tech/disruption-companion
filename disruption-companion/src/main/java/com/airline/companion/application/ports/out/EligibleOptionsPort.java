package com.airline.companion.application.ports.out;

import com.airline.companion.domain.model.BookingContext;
import com.airline.companion.domain.model.RebookingOption;

import java.util.List;

public interface EligibleOptionsPort {
    List<RebookingOption> getEligibleOptions(BookingContext tripContext);
}
