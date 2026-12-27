package com.selcukgulderen.ticketing.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.jayway.jsonpath.JsonPath;
import com.selcukgulderen.ticketing.shared.security.CurrentUser;
import com.selcukgulderen.ticketing.shared.security.Role;
import com.selcukgulderen.ticketing.user.User;
import com.selcukgulderen.ticketing.user.UserRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Starts the whole application. Tests create their own users and events, so they never share data. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(IntegrationTest.TestClock.class)
public abstract class IntegrationTest {

    protected static final String PASSWORD = "correct-horse-battery";

    @TestConfiguration
    public static class TestClock {
        @Bean
        @Primary
        MutableClock mutableClock() {
            return new MutableClock();
        }
    }

    /** A user with a real access token, obtained by logging in. */
    protected record Account(UUID id, String email, String accessToken, String refreshToken, Set<Role> roles) {
        public CurrentUser asCurrentUser() {
            return new CurrentUser(id, roles);
        }
    }

    @Autowired
    protected MockMvc mvc;
    @Autowired
    protected MutableClock clock;
    @Autowired
    protected UserRepository users;
    @Autowired
    private PasswordEncoder passwords;

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    protected Account account(Role... roles) throws Exception {
        String email = UUID.randomUUID() + "@test.local";
        User user = users.save(new User(email, passwords.encode(PASSWORD), Set.of(roles), Instant.now()));
        String body = login(email, PASSWORD).andReturn().getResponse().getContentAsString();
        return new Account(user.getId(), email, JsonPath.read(body, "$.accessToken"),
                JsonPath.read(body, "$.refreshToken"), Set.of(roles));
    }

    protected ResultActions login(String email, String password) throws Exception {
        return mvc.perform(json(post("/api/auth/login"),
                "{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password)));
    }

    protected ResultActions refresh(String refreshToken) throws Exception {
        return mvc.perform(json(post("/api/auth/refresh"), "{\"refreshToken\":\"%s\"}".formatted(refreshToken)));
    }

    protected UUID draftEvent(Account owner, int capacity) throws Exception {
        String body = mvc.perform(as(owner, json(post("/api/events"), eventJson("Concert", capacity, null))))
                .andReturn().getResponse().getContentAsString();
        return UUID.fromString(JsonPath.read(body, "$.id"));
    }

    protected UUID publishedEvent(Account owner, int capacity) throws Exception {
        UUID id = draftEvent(owner, capacity);
        mvc.perform(as(owner, post("/api/events/{id}/publish", id)));
        return id;
    }

    protected ResultActions reserve(Account customer, UUID eventId, int seats, String key) throws Exception {
        return mvc.perform(as(customer, json(post("/api/events/{id}/reservations", eventId),
                "{\"seats\":%d}".formatted(seats))).header("Idempotency-Key", key));
    }

    protected UUID reservation(Account customer, UUID eventId, int seats) throws Exception {
        String body = reserve(customer, eventId, seats, UUID.randomUUID().toString())
                .andReturn().getResponse().getContentAsString();
        return UUID.fromString(JsonPath.read(body, "$.id"));
    }

    protected ResultActions update(Account user, UUID eventId, String title, int capacity, long version)
            throws Exception {
        return mvc.perform(as(user, json(put("/api/events/{id}", eventId), eventJson(title, capacity, version))));
    }

    protected ResultActions view(Account user, UUID eventId) throws Exception {
        return mvc.perform(as(user, get("/api/events/{id}", eventId)));
    }

    /** Starts in 30 days and lasts two hours. */
    protected static String eventJson(String title, int capacity, Long version) {
        Instant start = Instant.now().plus(30, ChronoUnit.DAYS);
        return """
                {"title":"%s","venue":"Main Hall","startsAt":"%s","endsAt":"%s","capacity":%d,"version":%s}
                """.formatted(title, start, start.plus(2, ChronoUnit.HOURS), capacity, version);
    }

    protected static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
        return request.contentType(MediaType.APPLICATION_JSON).content(body);
    }

    protected static MockHttpServletRequestBuilder as(Account account, MockHttpServletRequestBuilder request) {
        return request.header("Authorization", "Bearer " + account.accessToken());
    }
}
