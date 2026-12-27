package com.selcukgulderen.ticketing;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.selcukgulderen.ticketing.shared.security.Role;
import com.selcukgulderen.ticketing.support.IntegrationTest;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.ResultActions;

class InputValidationTest extends IntegrationTest {

    @ParameterizedTest
    @ValueSource(strings = {"a@b", "no-at.example.com", "two@@example.com", "dot@example.", "space in@example.com"})
    void badEmailsAreRefused(String email) throws Exception {
        expectInvalid(register(email, PASSWORD), "email");
        expectInvalid(login(email, PASSWORD), "email");
    }

    @Test
    void passwordLimitCountsBytesBecauseBcryptDoes() throws Exception {
        String email = UUID.randomUUID() + "@test.local";
        expectInvalid(register(email, "ü".repeat(37)), "password");   // 37 letters, 74 bytes
        register(email, "ü".repeat(36)).andExpect(status().isCreated());
        login(email, "ü".repeat(36)).andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"A", "Two\\nlines", "Hidden\\u0000zero"})
    void badTitlesAreRefused(String title) throws Exception {
        Account organizer = account(Role.ORGANIZER);
        expectInvalid(mvc.perform(as(organizer, json(post("/api/events"), eventJson(title, 5, null)))), "title");
    }

    @Test
    void titlesMayUseAnyLanguageAndSymbol() throws Exception {
        Account organizer = account(Role.ORGANIZER);
        mvc.perform(as(organizer, json(post("/api/events"), eventJson("Müzik & <Sanat> 'gecesi' 🎷", 5, null))))
                .andExpect(status().isCreated());
    }

    @ParameterizedTest
    @ValueSource(strings = {"short", "has spaces in it", "emoji-🎷-key"})
    void badIdempotencyKeysAreRefused(String key) throws Exception {
        UUID event = publishedEvent(account(Role.ORGANIZER), 5);
        expectInvalid(reserve(account(Role.CUSTOMER), event, 1, key), "key");
    }

    @Test
    void badBodyIsStillNamedWhenAHeaderHasRulesToo() throws Exception {
        UUID event = publishedEvent(account(Role.ORGANIZER), 5);
        expectInvalid(reserve(account(Role.CUSTOMER), event, 0, "good-key"), "seats");
    }

    @Test
    void searchTextAndRefreshTokenHaveLimits() throws Exception {
        expectInvalid(mvc.perform(get("/api/events/public").param("q", "a".repeat(101))), "q");
        expectInvalid(refresh("too-short"), "refreshToken");
    }

    @Test
    void unreadableRequestsAlsoHaveACode() throws Exception {
        mvc.perform(json(post("/api/auth/login"), "{not json")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        mvc.perform(get("/api/events/public").param("from", "yesterday")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    private ResultActions register(String email, String password) throws Exception {
        return mvc.perform(json(post("/api/auth/register"),
                "{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password)));
    }

    private static void expectInvalid(ResultActions result, String field) throws Exception {
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors." + field).exists());
    }
}
