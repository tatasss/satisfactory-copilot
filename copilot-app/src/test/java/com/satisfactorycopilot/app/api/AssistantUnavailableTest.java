package com.satisfactorycopilot.app.api;

import com.satisfactorycopilot.app.FixtureDocs;
import com.satisfactorycopilot.app.assistant.AssistantFixtures;
import com.satisfactorycopilot.app.catalog.GameDataProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Sans clé API, ou avec une clé blanche, l'assistant est indisponible (D-131, D-134). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AssistantUnavailableTest {

    @TempDir
    static Path docsDir;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add(GameDataProperties.DOCS_DIR, () -> FixtureDocs.copyTo(docsDir).toString());
        // Comme compose.yaml quand la variable est absente : une chaîne vide, ou des espaces.
        registry.add("copilot.assistant.api-key", () -> "   ");
        registry.add("copilot.assistant.model", () -> "");
        registry.add("copilot.assistant.effort", () -> "");
    }

    @LocalServerPort
    int port;

    private HttpResponse<String> send(HttpRequest request) throws Exception {
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void the_status_says_unavailable_with_the_default_model_and_effort() throws Exception {
        HttpResponse<String> response = send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/assistant")).build());

        JsonNode status = JsonMapper.shared().readTree(response.body());
        assertThat(status.get("available").asBoolean()).isFalse();
        assertThat(status.get("defaultModel").asString()).isEqualTo("claude-sonnet-5-5");
        assertThat(status.get("defaultEffort").asString()).isEqualTo("medium");
    }

    @Test
    void a_question_is_a_503_assistant_unavailable() throws Exception {
        HttpResponse<String> response = send(HttpRequest.newBuilder(
                        URI.create("http://localhost:" + port + "/api/assistant/messages"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(AssistantFixtures.requestJson("Bonjour"))).build());

        assertThat(response.statusCode()).isEqualTo(503);
        JsonNode problem = JsonMapper.shared().readTree(response.body());
        assertThat(problem.get("type").asString()).isEqualTo("/problems/assistant-unavailable");
        assertThat(problem.get("detail").asString()).contains("ANTHROPIC_API_KEY");
    }
}
