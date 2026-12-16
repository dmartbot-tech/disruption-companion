package com.airline.companion.domain.service;

import com.airline.companion.domain.model.ConsolidatedSegmentState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalDateTime;
import java.util.List;

/** Evalúa las conexiones consecutivas del itinerario con el MCT establecido. */
public class ConnectionImpactAnalyzer {

    private static final Logger log = LoggerFactory.getLogger(ConnectionImpactAnalyzer.class);
    public static final int MINIMUM_CONNECTION_TIME_MINUTES = 45;

    public boolean isMissedConnection(List<ConsolidatedSegmentState> segmentStates) {
        if (segmentStates == null || segmentStates.size() < 2) {
            log.info("connection_analysis result=no_connection reason=fewer_than_two_segments");
            return false;
        }

        boolean missedConnection = false;
        for (int i = 0; i < segmentStates.size() - 1; i++) {
            ConsolidatedSegmentState arriving = segmentStates.get(i);
            ConsolidatedSegmentState departing = segmentStates.get(i + 1);
            LocalDateTime arrival = arriving.updatedArrival();
            LocalDateTime departure = departing.updatedDeparture();
            if (arrival == null || departure == null) {
                log.warn("connection_analysis result=unknown reason=missing_time arrival_segment={} departure_segment={} arrival={} departure={} mct_minutes={}",
                        arriving.segmentId(), departing.segmentId(), arrival, departure, MINIMUM_CONNECTION_TIME_MINUTES);
                continue;
            }

            LocalDateTime readyAt = arrival.plusMinutes(MINIMUM_CONNECTION_TIME_MINUTES);
            boolean missed = readyAt.isAfter(departure);
            log.info("connection_analysis arrival_segment={} departure_segment={} arrival={} mct_minutes={} ready_at={} departure={} missed_connection={}",
                    arriving.segmentId(), departing.segmentId(), arrival, MINIMUM_CONNECTION_TIME_MINUTES,
                    readyAt, departure, missed);
            missedConnection |= missed;
        }
        return missedConnection;
    }
}
