package com.airline.companion.infrastructure.ai;

import com.airline.companion.application.ports.out.MessageComposerPort;
import com.airline.companion.domain.guardrail.NotificationValidator;
import com.airline.companion.domain.model.BookingContext;
import com.airline.companion.domain.model.RebookingOption;

/** Uses the deterministic template without sending the context to an external model. */
public class GuardedMessageComposerAdapter implements MessageComposerPort {

    private final NotificationValidator validator = new NotificationValidator();

    @Override
    public String compose(BookingContext sanitizedContext, RebookingOption option, String gate, boolean rebooked) {
        return validator.safeTemplate(option, gate, rebooked);
    }
}