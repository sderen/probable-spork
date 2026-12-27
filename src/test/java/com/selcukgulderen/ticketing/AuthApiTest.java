package com.selcukgulderen.ticketing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.selcukgulderen.ticketing.audit.AuditAction;
import com.selcukgulderen.ticketing.audit.AuditLog;
import com.selcukgulderen.ticketing.audit.AuditLogRepository;
import com.selcukgulderen.ticketing.shared.security.Role;
import com.selcukgulderen.ticketing.support.IntegrationTest;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

class AuthApiTest extends IntegrationTest {

    @Autowired
    private AuditLogRepository audit;

    @Test
    void registeredUserIsACustomerWhateverTheySend() throws Exception {
        String email = UUID.randomUUID() + "@test.local";
        mvc.perform(json(post("/api/auth/register"),
                        "{\"email\":\"%s\",\"password\":\"%s\",\"roles\":[\"ADMIN\"]}".formatted(email, PASSWORD)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.roles", contains("CUSTOMER")))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
        login(email, PASSWORD).andExpect(status().isOk());
        assertThat(users.findByEmail(email).orElseThrow().getPasswordHash()).startsWith("$2");
        assertThat(users.findByEmail(email).orElseThrow().getLastLoginAt()).isNotNull();
    }

    @Test
    void emailIsUniqueIgnoringCase() throws Exception {
        String email = UUID.randomUUID() + "@test.local";
        register(email, PASSWORD).andExpect(status().isCreated());
        register(email.toUpperCase(java.util.Locale.ROOT), PASSWORD).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_ALREADY_USED"));
    }

    @Test
    void invalidRegistrationNamesTheFields() throws Exception {
        register("nope", "short").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors.email").exists())
                .andExpect(jsonPath("$.errors.password").exists());
    }

    @Test
    void wrongPasswordAndUnknownEmailLookTheSameAndAreAudited() throws Exception {
        Account user = account(Role.CUSTOMER);
        login(user.email(), "wrong-password").andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
        login("nobody@test.local", PASSWORD).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
        assertThat(audit.findByResourceId(user.id())).extracting(AuditLog::getAction)
                .containsExactlyInAnyOrder(AuditAction.LOGIN_SUCCEEDED, AuditAction.LOGIN_FAILED);
    }

    @Test
    void refreshTokenWorksOnceAndReuseEndsTheSession() throws Exception {
        Account user = account(Role.CUSTOMER);
        String second = JsonPath.read(refresh(user.refreshToken()).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.refreshToken");

        refresh(user.refreshToken()).andExpect(status().isUnauthorized());
        // The newer token belongs to the same family, so it is dead too.
        refresh(second).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"));
        assertThat(audit.findByResourceId(user.id())).extracting(AuditLog::getAction)
                .contains(AuditAction.REFRESH_TOKEN_REUSED);
    }

    @Test
    void refreshTokenExpires() throws Exception {
        Account user = account(Role.CUSTOMER);
        clock.advance(Duration.ofDays(7).plusSeconds(1));
        refresh(user.refreshToken()).andExpect(status().isUnauthorized());
    }

    @Test
    void newRolesArriveWithTheNextToken() throws Exception {
        Account admin = account(Role.ADMIN);
        Account user = account(Role.CUSTOMER);
        mvc.perform(as(admin, json(put("/api/admin/users/{id}/roles", user.id()), "{\"roles\":[\"ORGANIZER\"]}")))
                .andExpect(status().isOk());

        String token = JsonPath.read(refresh(user.refreshToken())
                .andReturn().getResponse().getContentAsString(), "$.accessToken");
        mvc.perform(get("/api/events").header("Authorization", "Bearer " + token)).andExpect(status().isOk());
    }

    @Test
    void missingBrokenAndForgedTokensAreRefused() throws Exception {
        mvc.perform(get("/api/reservations")).andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", "Bearer"))
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        mvc.perform(get("/api/reservations").header("Authorization", "Bearer nonsense"))
                .andExpect(status().isUnauthorized());

        // Same signature, but the payload now claims to be an admin.
        String[] parts = account(Role.CUSTOMER).accessToken().split("\\.");
        String payload = new String(java.util.Base64.getUrlDecoder().decode(parts[1]),
                java.nio.charset.StandardCharsets.UTF_8).replace("CUSTOMER", "ADMIN");
        String forged = parts[0] + "." + java.util.Base64.getUrlEncoder().withoutPadding()
                .encodeToString(payload.getBytes(java.nio.charset.StandardCharsets.UTF_8)) + "." + parts[2];
        mvc.perform(get("/api/events").header("Authorization", "Bearer " + forged))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void expiredAccessTokenIsRefused() throws Exception {
        clock.advance(Duration.ofHours(-1));   // issue a token that ended 45 minutes ago
        Account user = account(Role.CUSTOMER);
        mvc.perform(as(user, get("/api/reservations"))).andExpect(status().isUnauthorized());
    }

    private ResultActions register(String email, String password) throws Exception {
        return mvc.perform(json(post("/api/auth/register"),
                "{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password)));
    }
}
