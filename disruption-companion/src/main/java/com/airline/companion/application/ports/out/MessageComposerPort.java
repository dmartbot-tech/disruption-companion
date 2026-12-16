package com.airline.companion.application.ports.out;

import com.airline.companion.domain.model.BookingContext;
import com.airline.companion.domain.model.RebookingOption;

public interface MessageComposerPort {
    String compose(BookingContext sanitizedContext, RebookingOption option, String gate, boolean rebooked);
}