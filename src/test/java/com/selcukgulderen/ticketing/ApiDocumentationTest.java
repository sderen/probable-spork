package com.selcukgulderen.ticketing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.selcukgulderen.ticketing.shared.error.ErrorCode;
import com.selcukgulderen.ticketing.support.IntegrationTest;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class ApiDocumentationTest extends IntegrationTest {

    @Autowired
    private JsonMapper json;

    private JsonNode api;

    @BeforeEach
    void readSpec() throws Exception {
        api = json.readTree(mvc.perform(get("/v3/api-docs")).andReturn().getResponse()
                .getContentAsString(StandardCharsets.UTF_8));
    }

    @Test
    void everyErrorCodeIsDocumentedOnSomeEndpoint() {
        String paths = api.get("paths").toString();
        assertThat(ErrorCode.values()).allSatisfy(code -> assertThat(paths).contains("\"" + code.name() + "\""));
    }

    @Test
    void reserveDocumentsItsRealAnswers() {
        JsonNode responses = api.at("/paths/~1api~1events~1{eventId}~1reservations/post/responses");
        assertThat(responses.propertyNames())
                .containsExactlyInAnyOrder("201", "400", "401", "403", "404", "409", "422", "429", "500", "503");
        assertThat(responses.at("/409/content/application~1problem+json/examples").propertyNames())
                .containsExactlyInAnyOrder("EVENT_NOT_PUBLISHED", "EVENT_ALREADY_STARTED", "NOT_ENOUGH_SEATS");
    }

    /** To update the file: curl -s localhost:8080/v3/api-docs | jq . > docs/openapi.json */
    @Test
    void committedSpecIsUpToDate() throws Exception {
        JsonNode committed = json.readTree(Files.readString(Path.of("docs/openapi.json")));
        assertThat(committed.get("paths")).isEqualTo(api.get("paths"));
        assertThat(committed.get("components")).isEqualTo(api.get("components"));
    }
}
