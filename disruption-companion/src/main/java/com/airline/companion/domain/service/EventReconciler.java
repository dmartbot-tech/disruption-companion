package com.airline.companion.domain.service;

import com.airline.companion.domain.model.ConsolidatedSegmentState;
import com.airline.companion.domain.model.FlightSegment;
import com.airline.companion.domain.model.OperationalEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Reconcilia los eventos por tramo, autoridad de la fuente y frescura. */
public class EventReconciler {

    private static final Logger log = LoggerFactory.getLogger(EventReconciler.class);
    private static final List<String> FLIGHT_HIERARCHY = List.of("OPS_CORE", "AIRPORT_FEED", "LEGACY_MIRROR");
    private static final List<String> GATE_HIERARCHY = List.of("AIRPORT_FEED", "OPS_CORE", "LEGACY_MIRROR");

    public List<ConsolidatedSegmentState> reconcile(
            List<OperationalEvent> events, Set<String> sourcesDegraded) {
        return reconcile(events, sourcesDegraded, List.of());
    }

    public List<ConsolidatedSegmentState> reconcile(
            List<OperationalEvent> events, Set<String> sourcesDegraded, List<FlightSegment> segments) {
        // LinkedHashMap conserva el orden del itinerario o, sin él, el de los eventos.
        Map<String, List<OperationalEvent>> bySegment = new LinkedHashMap<>();
        Map<String, FlightSegment> segmentsById = new LinkedHashMap<>();
        for (FlightSegment segment : segments) {
            if (segmentsById.putIfAbsent(segment.id(), segment) != null) {
                throw new IllegalArgumentException("Duplicate segment id: " + segment.id());
            }
            bySegment.put(segment.id(), new ArrayList<>());
        }

        for (OperationalEvent event : events) {
            if (event.source() != null && sourcesDegraded.contains(event.source())) {
                log.warn("event_discarded reason=degraded_source event_id={} segment_id={} type={} source={} recorded_at={}",
                        event.id(), event.segmentId(), event.type(), event.source(), event.recordedAt());
            } else if (event.source() == null || !FLIGHT_HIERARCHY.contains(event.source()) || event.recordedAt() == null) {
                log.warn("event_discarded reason=untrusted_source_or_missing_timestamp event_id={} segment_id={}",
                        event.id(), event.segmentId());
            } else if (!segments.isEmpty() && !segmentsById.containsKey(event.segmentId())) {
                log.warn("event_discarded reason=segment_not_in_itinerary event_id={} segment_id={} type={} source={}",
                        event.id(), event.segmentId(), event.type(), event.source());
            } else {
                bySegment.computeIfAbsent(event.segmentId(), ignored -> new ArrayList<>()).add(event);
            }
        }

        List<ConsolidatedSegmentState> states = new ArrayList<>();
        for (Map.Entry<String, List<OperationalEvent>> entry : bySegment.entrySet()) {
            String segmentId = entry.getKey();
            FlightSegment segment = segmentsById.get(segmentId);
            OperationalEvent delayEvent = bestEventByType(entry.getValue(), OperationalEvent.EventType.DELAY);
            OperationalEvent gateEvent = bestEventByType(entry.getValue(), OperationalEvent.EventType.GATE_CHANGE);

            int delayMinutes = delayEvent != null && delayEvent.details().containsKey("delay_minutes")
                    ? ((Number) delayEvent.details().get("delay_minutes")).intValue() : 0;
            String newGate = gateEvent != null && gateEvent.details().get("gate") != null
                    ? gateEvent.details().get("gate").toString() : null;

            LocalDateTime updatedDeparture = segment != null && segment.scheduledDeparture() != null
                    ? segment.scheduledDeparture().plusMinutes(delayMinutes) : null;
            if (delayEvent != null && delayEvent.details().get("new_departure") != null) {
                String departure = delayEvent.details().get("new_departure").toString();
                if (departure.contains("T")) {
                    updatedDeparture = LocalDateTime.parse(departure);
                } else if (updatedDeparture != null) {
                    updatedDeparture = updatedDeparture.toLocalDate().atTime(LocalTime.parse(departure));
                }
            }
            LocalDateTime updatedArrival = segment != null && segment.scheduledArrival() != null
                    ? segment.scheduledArrival().plusMinutes(delayMinutes) : null;

            states.add(new ConsolidatedSegmentState(segmentId,
                    segment != null ? segment.flightNumber() : delayEvent != null ? delayEvent.id() : "",
                    updatedDeparture, updatedArrival, newGate != null, newGate, delayMinutes));
        }
        return states;
    }

    private OperationalEvent bestEventByType(List<OperationalEvent> events, OperationalEvent.EventType type) {
        List<String> hierarchy = type == OperationalEvent.EventType.GATE_CHANGE ? GATE_HIERARCHY : FLIGHT_HIERARCHY;
        Comparator<OperationalEvent> priority = Comparator
                .comparingInt((OperationalEvent event) -> sourceRank(hierarchy, event.source()))
                .thenComparing(event -> event.recordedAt().toInstant(), Comparator.reverseOrder());
        List<OperationalEvent> candidates = events.stream()
                .filter(event -> event.type() == type)
                .sorted(priority)
                .toList();
        if (candidates.isEmpty()) return null;

        OperationalEvent selected = candidates.get(0);
        log.info("event_selected event_id={} segment_id={} type={} source={} recorded_at={}",
                selected.id(), selected.segmentId(), type, selected.source(), selected.recordedAt());
        for (int i = 1; i < candidates.size(); i++) {
            OperationalEvent discarded = candidates.get(i);
            String reason = sourceRank(hierarchy, discarded.source()) > sourceRank(hierarchy, selected.source())
                    ? "lower_source_priority" : "older_or_competing_event";
            log.info("event_discarded reason={} event_id={} segment_id={} type={} source={} recorded_at={} selected_event_id={}",
                    reason, discarded.id(), discarded.segmentId(), type, discarded.source(),
                    discarded.recordedAt(), selected.id());
        }
        return selected;
    }

    private int sourceRank(List<String> hierarchy, String source) {
        if (source == null) return hierarchy.size();
        int rank = hierarchy.indexOf(source);
        return rank >= 0 ? rank : hierarchy.size();
    }
}
