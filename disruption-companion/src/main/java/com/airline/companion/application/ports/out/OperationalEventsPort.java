package com.airline.companion.application.ports.out;

import com.airline.companion.domain.model.OperationalEvent;
import java.util.List;
import java.util.Set;

public interface OperationalEventsPort {
    List<OperationalEvent> getOperationalEvents(List<String> segmentIds);

    /** Fuentes degradadas de la respuesta operacional, proporcionadas por el adaptador. */
    default Set<String> getDegradedSources() { return Set.of(); }
}
