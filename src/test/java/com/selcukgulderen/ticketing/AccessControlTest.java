package com.selcukgulderen.ticketing;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.selcukgulderen.ticketing.shared.security.Role;
import com.selcukgulderen.ticketing.support.IntegrationTest;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Who may do what. */
class AccessControlTest extends IntegrationTest {

    @ParameterizedTest(name = "{0}: create event {1}, reserve {2}, list events {3}, change roles {4}, metrics {5}")
    @CsvSource({
            "ADMIN,     201, 201, 200, 200, 200",
            "ORGANIZER, 201, 403, 200, 403, 403",
            "CUSTOMER,  403, 201, 403, 403, 403",
    })
    void rolesDecideWhichActionsAreOpen(Role role, int create, int reserve, int list, int changeRoles, int metrics)
            throws Exception {
        Account caller = account(role);
        UUID event = publishedEvent(account(Role.ORGANIZER), 5);
        UUID someone = account(Role.CUSTOMER).id();

        mvc.perform(as(caller, json(post("/api/events"), eventJson("Mine", 5, null))))
                .andExpect(status().is(create));
        reserve(caller, event, 1, "first-key").andExpect(status().is(reserve));
        mvc.perform(as(caller, get("/api/events"))).andExpect(status().is(list));
        mvc.perform(as(caller, json(put("/api/admin/users/{id}/roles", someone), "{\"roles\":[\"CUSTOMER\"]}")))
                .andExpect(status().is(changeRoles));
        mvc.perform(as(caller, get("/actuator/metrics"))).andExpect(status().is(metrics));
    }

    @Test
    void organizerCannotTouchAnotherOrganizersEvent() throws Exception {
        Account owner = account(Role.ORGANIZER);
        Account other = account(Role.ORGANIZER);
        UUID published = publishedEvent(owner, 5);
        UUID draft = draftEvent(owner, 5);

        update(other, published, "Taken over", 5, 1).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_EVENT_OWNER"));
        mvc.perform(as(other, delete("/api/events/{id}", published))).andExpect(status().isForbidden());
        mvc.perform(as(other, post("/api/events/{id}/publish", draft))).andExpect(status().isNotFound());
        view(other, draft).andExpect(status().isNotFound());
        view(owner, draft).andExpect(status().isOk());
    }

    @Test
    void adminCanChangeAnyEventAndReservation() throws Exception {
        Account admin = account(Role.ADMIN);
        UUID draft = draftEvent(account(Role.ORGANIZER), 5);
        update(admin, draft, "Fixed by admin", 5, 0).andExpect(status().isOk());
        mvc.perform(as(admin, post("/api/events/{id}/publish", draft))).andExpect(status().isOk());
        UUID reservation = reservation(account(Role.CUSTOMER), draft, 1);
        mvc.perform(as(admin, post("/api/reservations/{id}/cancel", reservation))).andExpect(status().isOk());
    }

    @Test
    void customerCannotSeeOrChangeAnothersReservation() throws Exception {
        UUID event = publishedEvent(account(Role.ORGANIZER), 5);
        UUID reservation = reservation(account(Role.CUSTOMER), event, 1);
        Account other = account(Role.CUSTOMER);
        mvc.perform(as(other, post("/api/reservations/{id}/confirm", reservation))).andExpect(status().isNotFound());
        mvc.perform(as(other, post("/api/reservations/{id}/cancel", reservation))).andExpect(status().isNotFound());
    }

    @Test
    void healthDocsAndPublicEventsNeedNoLogin() throws Exception {
        for (String path : new String[] {"/actuator/health", "/v3/api-docs", "/api/events/public"}) {
            mvc.perform(get(path)).andExpect(status().isOk());
        }
        mvc.perform(get("/api/events")).andExpect(status().isUnauthorized());
    }
}
