package com.selcukgulderen.ticketing.reservation;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.util.function.ToDoubleFunction;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Measures the database on a schedule and shows the last result as gauges.
 * Two of them check the service itself: is the expiry job keeping up, and do the seat counters add up?
 */
@Component
class InventoryMetrics {

    private final ReservationRepository repository;
    private final ReservationProperties properties;
    private final Clock clock;
    /** Null while the database cannot be read, so charts show a gap instead of an old number. */
    private volatile Inventory latest;

    InventoryMetrics(ReservationRepository repository, ReservationProperties properties, Clock clock,
                     MeterRegistry metrics) {
        this.repository = repository;
        this.properties = properties;
        this.clock = clock;
        gauge(metrics, "ticketing.events.upcoming", "Published events that have not started", Inventory::upcomingEvents);
        gauge(metrics, "ticketing.seats.capacity", "Seats in upcoming events", Inventory::capacity);
        gauge(metrics, "ticketing.seats.reserved", "Seats held or sold in upcoming events", Inventory::reservedSeats);
        gauge(metrics, "ticketing.seats.pending", "Seats held but not yet confirmed", Inventory::pendingSeats);
        gauge(metrics, "ticketing.holds.overdue", "Holds the expiry job missed", Inventory::overdueHolds);
        gauge(metrics, "ticketing.events.mismatched", "Events whose seat counter is wrong", Inventory::mismatchedEvents);
    }

    @Scheduled(fixedDelayString = "${app.reservation.inventory-metrics-interval}")
    void refresh() {
        Instant now = clock.instant();
        try {
            // One full interval late is normal. Two means the job is stuck.
            latest = repository.measureInventory(now, now.minus(properties.expiryCheckInterval().multipliedBy(2)));
        } catch (RuntimeException e) {
            latest = null;
            throw e;
        }
    }

    private void gauge(MeterRegistry metrics, String name, String description, ToDoubleFunction<Inventory> value) {
        Gauge.builder(name, this, self -> {
            Inventory inventory = self.latest;
            return inventory == null ? Double.NaN : value.applyAsDouble(inventory);
        }).description(description).register(metrics);
    }
}
