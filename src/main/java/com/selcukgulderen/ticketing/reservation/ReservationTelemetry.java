package com.selcukgulderen.ticketing.reservation;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Counts and logs reservation changes, only after they are committed. A rolled back reservation never
 * reaches a dashboard, and the reservation logic does not need to know about metrics.
 */
@Component
class ReservationTelemetry {

    private static final Logger log = LoggerFactory.getLogger(ReservationTelemetry.class);

    private final Map<ReservationChange, Counter> reservations = new EnumMap<>(ReservationChange.class);
    private final Map<ReservationChange, Counter> seats = new EnumMap<>(ReservationChange.class);

    /** Event and user ids are left out of the tags: each new value would be a new time series. They are in the logs. */
    ReservationTelemetry(MeterRegistry metrics) {
        for (ReservationChange change : ReservationChange.values()) {
            String tag = change.name().toLowerCase(Locale.ROOT);
            reservations.put(change, Counter.builder("ticketing.reservations")
                    .description("Reservation changes").tag("change", tag).register(metrics));
            seats.put(change, Counter.builder("ticketing.reservation.seats")
                    .description("Seats in those reservation changes").tag("change", tag).register(metrics));
        }
    }

    @TransactionalEventListener
    void onCommitted(ReservationChanged event) {
        reservations.get(event.change()).increment();
        seats.get(event.change()).increment(event.seats());
        log.atInfo()
                .addKeyValue("change", event.change())
                .addKeyValue("reservationId", event.reservationId())
                .addKeyValue("eventId", event.eventId())
                .addKeyValue("seats", event.seats())
                .log("Reservation {}: {} seats", event.change(), event.seats());
    }
}
