package com.airline.companion.domain.guardrail;

import com.airline.companion.domain.model.BookingContext;
import com.airline.companion.domain.model.Passenger;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** Creates a separate context with passenger names and contact details masked. */
public class PiiSanitizer {

    public BookingContext sanitize(BookingContext context) {
        Objects.requireNonNull(context, "context");
        List<Passenger> passengers = new ArrayList<>(context.passengers().size());
        for (Passenger passenger : context.passengers()) {
            int number = passengers.size() + 1;
            passengers.add(new Passenger(
                    passenger.id(),
                    passenger.firstName() == null ? null : "[PASSENGER_" + number + "]",
                    passenger.lastName() == null ? null : "[REDACTED_NAME]",
                    passenger.type(),
                    passenger.age(),
                    mask(passenger.documentId(), "[REDACTED_DOC]"),
                    mask(passenger.email(), "[REDACTED_EMAIL]"),
                    mask(passenger.phone(), "[REDACTED_PHONE]"),
                    passenger.loyaltyStatus()));
        }
        return new BookingContext("[REDACTED_BOOKING]", List.copyOf(passengers), context.segments(),
                context.fareCondition(), context._meta());
    }

    private Optional<String> mask(Optional<String> value, String replacement) {
        return value == null ? null : value.map(ignored -> replacement);
    }
}