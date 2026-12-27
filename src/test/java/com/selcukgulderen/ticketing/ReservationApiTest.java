package com.selcukgulderen.ticketing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.selcukgulderen.ticketing.audit.AuditAction;
import com.selcukgulderen.ticketing.audit.AuditLog;
import com.selcukgulderen.ticketing.audit.AuditLogRepository;
import com.selcukgulderen.ticketing.reservation.ReservationService;
import com.selcukgulderen.ticketing.shared.security.Role;
import com.selcukgulderen.ticketing.support.IntegrationTest;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

class ReservationApiTest extends IntegrationTest {

    @Autowired
    private ReservationService reservations;
    @Autowired
    private AuditLogRepository audit;

    private Account customer;
    private UUID event;

    @BeforeEach
    void anEventWithTenSeats() throws Exception {
        customer = account(Role.CUSTOMER);
        event = publishedEvent(account(Role.ORGANIZER), 10);
    }

    @Test
    void reserveConfirmCancel() throws Exception {
        UUID id = reservation(customer, event, 4);
        expectAvailable(6);
        change(id, "confirm").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CONFIRMED"));
        expectAvailable(6);
        change(id, "cancel").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
        expectAvailable(10);

        assertThat(audit.findByResourceId(id)).allMatch(row -> customer.id().equals(row.getActorId()))
                .extracting(AuditLog::getAction).containsExactlyInAnyOrder(AuditAction.RESERVATION_CREATED,
                        AuditAction.RESERVATION_CONFIRMED, AuditAction.RESERVATION_CANCELLED);
        mvc.perform(as(customer, get("/api/reservations")))
                .andExpect(jsonPath("$.items[*].id", contains(id.toString())));
    }

    @Test
    void repeatedCancelReleasesSeatsOnce() throws Exception {
        reservation(customer, event, 5);
        UUID id = reservation(customer, event, 3);
        change(id, "cancel").andExpect(status().isOk());
        change(id, "cancel").andExpect(status().isOk());
        expectAvailable(5);
        change(id, "confirm").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RESERVATION_CANCELLED"));
    }

    @Test
    void tooManySeatsAreRefused() throws Exception {
        reserve(customer, event, 11, "first-key").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NOT_ENOUGH_SEATS"));
        reserve(customer, event, 0, "first-key").andExpect(status().isBadRequest());
        expectAvailable(10);
    }

    @Test
    void sameKeyReplaysTheFirstAnswer() throws Exception {
        String first = reserve(customer, event, 2, "first-key").andExpect(status().isCreated())
                .andExpect(header().string("Idempotency-Replayed", "false"))
                .andReturn().getResponse().getContentAsString();
        String second = reserve(customer, event, 2, "first-key").andExpect(status().isCreated())
                .andExpect(header().string("Idempotency-Replayed", "true"))
                .andReturn().getResponse().getContentAsString();
        assertThat(second).isEqualTo(first);
        expectAvailable(8);
    }

    @Test
    void sameKeyForADifferentRequestIsRefused() throws Exception {
        reserve(customer, event, 2, "first-key").andExpect(status().isCreated());
        reserve(customer, event, 3, "first-key").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
        UUID otherEvent = publishedEvent(account(Role.ORGANIZER), 10);
        reserve(customer, otherEvent, 2, "first-key").andExpect(status().isUnprocessableContent());
    }

    @Test
    void keysOfDifferentCustomersDoNotCollide() throws Exception {
        reserve(customer, event, 2, "first-key").andExpect(status().isCreated());
        reserve(account(Role.CUSTOMER), event, 2, "first-key").andExpect(status().isCreated())
                .andExpect(header().string("Idempotency-Replayed", "false"));
        expectAvailable(6);
    }

    @Test
    void failedRequestDoesNotUseUpTheKey() throws Exception {
        UUID blocker = reservation(customer, event, 10);
        reserve(customer, event, 1, "first-key").andExpect(status().isConflict());
        change(blocker, "cancel");
        reserve(customer, event, 1, "first-key").andExpect(status().isCreated());
    }

    @Test
    void keyCanBeUsedAgainAfterADay() throws Exception {
        String first = reserve(customer, event, 1, "first-key").andReturn().getResponse().getContentAsString();
        clock.advance(Duration.ofHours(24).plusSeconds(1));
        String second = reserve(customer, event, 1, "first-key").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<String>read(second, "$.id")).isNotEqualTo(JsonPath.read(first, "$.id"));
    }

    @Test
    void keyIsRequired() throws Exception {
        mvc.perform(as(customer, json(post("/api/events/{id}/reservations", event), "{\"seats\":1}")))
                .andExpect(status().isBadRequest());
        reserve(customer, event, 1, " ").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void unconfirmedHoldExpiresAndConfirmedOneDoesNot() throws Exception {
        UUID forgotten = reservation(customer, event, 4);
        UUID confirmed = reservation(customer, event, 3);
        change(confirmed, "confirm");
        clock.advance(Duration.ofMinutes(15).plusSeconds(1));

        change(forgotten, "confirm").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RESERVATION_EXPIRED"));
        assertThat(reservations.expireOverdue(event)).isEqualTo(1);
        assertThat(reservations.expireOverdue(event)).isZero();
        expectAvailable(7);
        assertThat(audit.findByResourceId(forgotten)).filteredOn(r -> r.getAction() == AuditAction.RESERVATION_EXPIRED)
                .singleElement().satisfies(row -> assertThat(row.getActorId()).isNull());
    }

    @Test
    void confirmedReservationCannotBeCancelledOnceTheEventStarted() throws Exception {
        UUID id = reservation(customer, event, 1);
        change(id, "confirm");
        clock.advance(Duration.ofDays(31));
        change(id, "cancel").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EVENT_ALREADY_STARTED"));
    }

    private ResultActions change(UUID reservationId, String action) throws Exception {
        return mvc.perform(as(customer, post("/api/reservations/{id}/" + action, reservationId)));
    }

    private void expectAvailable(int seats) throws Exception {
        view(customer, event).andExpect(jsonPath("$.availableSeats").value(seats));
    }
}
