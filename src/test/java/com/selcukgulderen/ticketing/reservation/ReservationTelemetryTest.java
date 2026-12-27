package com.selcukgulderen.ticketing.reservation;

import static org.assertj.core.api.Assertions.assertThat;

import com.selcukgulderen.ticketing.shared.security.Role;
import com.selcukgulderen.ticketing.support.IntegrationTest;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

class ReservationTelemetryTest extends IntegrationTest {

    @Autowired
    private MeterRegistry metrics;
    @Autowired
    private ReservationService service;
    @Autowired
    private InventoryMetrics inventory;
    @Autowired
    private TransactionTemplate transaction;
    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void onlyCommittedReservationsAreCounted() throws Exception {
        UUID event = publishedEvent(account(Role.ORGANIZER), 10);
        Account customer = account(Role.CUSTOMER);
        double reservations = counter("ticketing.reservations", "change", "created");
        double seats = counter("ticketing.reservation.seats", "change", "created");

        transaction.executeWithoutResult(status -> {
            service.reserve(event, 3, customer.asCurrentUser());
            status.setRollbackOnly();
        });
        assertThat(counter("ticketing.reservations", "change", "created")).isEqualTo(reservations);

        service.reserve(event, 3, customer.asCurrentUser());
        assertThat(counter("ticketing.reservations", "change", "created")).isEqualTo(reservations + 1);
        assertThat(counter("ticketing.reservation.seats", "change", "created")).isEqualTo(seats + 3);
    }

    @Test
    void refusalsAndReplaysAreCounted() throws Exception {
        UUID event = publishedEvent(account(Role.ORGANIZER), 1);
        Account customer = account(Role.CUSTOMER);
        double refused = counter("ticketing.business.failures", "code", "NOT_ENOUGH_SEATS");
        double replays = metrics.get("ticketing.idempotency.replays").counter().count();

        reserve(customer, event, 1, "first-key");
        reserve(customer, event, 1, "first-key");
        reserve(customer, event, 1, "other-key");

        assertThat(metrics.get("ticketing.idempotency.replays").counter().count()).isEqualTo(replays + 1);
        assertThat(counter("ticketing.business.failures", "code", "NOT_ENOUGH_SEATS")).isEqualTo(refused + 1);
    }

    @Test
    void wrongSeatCounterAndMissedHoldsAreNoticed() throws Exception {
        UUID event = publishedEvent(account(Role.ORGANIZER), 10);
        service.reserve(event, 2, account(Role.CUSTOMER).asCurrentUser());
        inventory.refresh();
        double mismatched = gauge("ticketing.events.mismatched");
        double overdue = gauge("ticketing.holds.overdue");

        jdbc.update("update events set reserved_seats = 1 where id = ?", event);
        clock.advance(Duration.ofDays(1));
        inventory.refresh();

        assertThat(gauge("ticketing.events.mismatched")).isEqualTo(mismatched + 1);
        assertThat(gauge("ticketing.holds.overdue")).isGreaterThan(overdue);
        jdbc.update("update events set reserved_seats = 2 where id = ?", event);
    }

    private double counter(String name, String tag, String value) {
        return metrics.get(name).tag(tag, value).counter().count();
    }

    private double gauge(String name) {
        return metrics.get(name).gauge().value();
    }
}
