package com.selcukgulderen.ticketing;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.selcukgulderen.ticketing.shared.security.Role;
import com.selcukgulderen.ticketing.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;

@TestPropertySource(properties = {"app.rate-limit.auth-per-minute=3", "app.rate-limit.api-per-minute=5"})
@DirtiesContext(classMode = DirtiesContext.ClassMode.BEFORE_EACH_TEST_METHOD)   // each test starts with full buckets
class RateLimitTest extends IntegrationTest {

    @Test
    void guessingPasswordsIsStopped() throws Exception {
        for (int i = 0; i < 3; i++) {
            login("victim@test.local", "guess-" + i).andExpect(status().isUnauthorized());
        }
        login("victim@test.local", "guess-4").andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"));
    }

    @Test
    void oneBusyUserDoesNotBlockAnother() throws Exception {
        Account busy = account(Role.CUSTOMER);
        Account calm = account(Role.CUSTOMER);
        for (int i = 0; i < 5; i++) {
            mvc.perform(as(busy, get("/api/reservations"))).andExpect(status().isOk());
        }
        mvc.perform(as(busy, get("/api/reservations"))).andExpect(status().isTooManyRequests());
        mvc.perform(as(calm, get("/api/reservations"))).andExpect(status().isOk());
    }
}
