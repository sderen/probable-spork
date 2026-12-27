package com.selcukgulderen.ticketing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.selcukgulderen.ticketing.audit.AuditAction;
import com.selcukgulderen.ticketing.audit.AuditLog;
import com.selcukgulderen.ticketing.audit.AuditLogRepository;
import com.selcukgulderen.ticketing.shared.security.Role;
import com.selcukgulderen.ticketing.support.IntegrationTest;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class EventApiTest extends IntegrationTest {

    @Autowired
    private AuditLogRepository audit;

    @Test
    void draftBecomesPublicOnlyWhenPublished() throws Exception {
        Account organizer = account(Role.ORGANIZER);
        UUID id = draftEvent(organizer, 50);
        String title = "Show " + id;
        update(organizer, id, title, 50, 0).andExpect(status().isOk());

        mvc.perform(get("/api/events/public").param("q", title)).andExpect(jsonPath("$.items", hasSize(0)));
        mvc.perform(as(organizer, post("/api/events/{id}/publish", id))).andExpect(status().isOk())
                .andExpect(jsonPath("$.published").value(true));
        mvc.perform(get("/api/events/public").param("q", title)).andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].availableSeats").value(50));
        assertThat(audit.findByResourceId(id)).extracting(AuditLog::getAction).containsExactlyInAnyOrder(
                AuditAction.EVENT_CREATED, AuditAction.EVENT_UPDATED, AuditAction.EVENT_PUBLISHED);
    }

    @Test
    void publicSearchFiltersByDateAndTreatsWildcardsAsText() throws Exception {
        Account organizer = account(Role.ORGANIZER);
        UUID id = publishedEvent(organizer, 5);
        update(organizer, id, "100% Jazz " + id, 5, 1).andExpect(status().isOk());

        mvc.perform(get("/api/events/public").param("q", "100% jazz " + id))
                .andExpect(jsonPath("$.items", hasSize(1)));
        mvc.perform(get("/api/events/public").param("q", "1_0% jazz " + id))
                .andExpect(jsonPath("$.items", hasSize(0)));
        mvc.perform(get("/api/events/public").param("q", id.toString())
                        .param("to", Instant.now().plus(1, ChronoUnit.DAYS).toString()))
                .andExpect(jsonPath("$.items", hasSize(0)));
        mvc.perform(get("/api/events/public").param("q", id.toString())
                        .param("from", Instant.now().plus(29, ChronoUnit.DAYS).toString())
                        .param("to", Instant.now().plus(31, ChronoUnit.DAYS).toString()))
                .andExpect(jsonPath("$.items", hasSize(1)));
    }

    @Test
    void badParametersAreTheCallersFault() throws Exception {
        mvc.perform(get("/api/events/public").param("from", "yesterday")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/events/public").param("size", "101")).andExpect(status().isBadRequest());
    }

    @Test
    void secondEditOfTheSameVersionIsRefused() throws Exception {
        Account organizer = account(Role.ORGANIZER);
        UUID id = draftEvent(organizer, 50);
        update(organizer, id, "First", 50, 0).andExpect(jsonPath("$.version").value(1));
        update(organizer, id, "Second", 50, 0).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EVENT_CHANGED"));
    }

    @Test
    void bookingsDoNotMakeAnOrganizersEditStale() throws Exception {
        Account organizer = account(Role.ORGANIZER);
        UUID id = publishedEvent(organizer, 50);   // version 1
        reservation(account(Role.CUSTOMER), id, 2);
        update(organizer, id, "Still editable", 50, 1).andExpect(status().isOk())
                .andExpect(jsonPath("$.availableSeats").value(48));
    }

    @Test
    void onlyEventsWithoutReservationsCanBeDeleted() throws Exception {
        Account organizer = account(Role.ORGANIZER);
        UUID unused = publishedEvent(organizer, 5);
        UUID used = publishedEvent(organizer, 5);
        reservation(account(Role.CUSTOMER), used, 1);

        mvc.perform(as(organizer, delete("/api/events/{id}", unused))).andExpect(status().isNoContent());
        view(organizer, unused).andExpect(status().isNotFound());
        mvc.perform(as(organizer, delete("/api/events/{id}", used))).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EVENT_HAS_RESERVATIONS"));
    }

    @Test
    void organizerListsOnlyOwnEventsAndAdminListsAnyones() throws Exception {
        Account organizer = account(Role.ORGANIZER);
        Account other = account(Role.ORGANIZER);
        UUID mine = draftEvent(organizer, 5);
        UUID theirs = draftEvent(other, 5);

        mvc.perform(as(organizer, get("/api/events")))
                .andExpect(jsonPath("$.items[*].id", hasItem(mine.toString())))
                .andExpect(jsonPath("$.items[*].id", not(hasItem(theirs.toString()))));
        mvc.perform(as(organizer, get("/api/events").param("ownerId", other.id().toString())))
                .andExpect(status().isForbidden());
        mvc.perform(as(account(Role.ADMIN), get("/api/events").param("ownerId", other.id().toString())))
                .andExpect(jsonPath("$.items", hasSize(1)));
    }
}
