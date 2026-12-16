package com.airline.companion.application.ports.out;

import com.airline.companion.domain.model.BookingContext;
import java.util.Optional;

public interface TripContextPort {
    Optional<BookingContext> getTripContext(String bookingId);
}
