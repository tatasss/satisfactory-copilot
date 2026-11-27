package com.satisfactorycopilot.app;

import com.satisfactorycopilot.app.catalog.GameDataProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Application complète sur la fixture copiée dans un dossier temporaire (D-26). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ExtendWith(OutputCaptureExtension.class)
class CopilotApplicationTest {

    @TempDir
    static Path docsDir;

    @DynamicPropertySource
    static void docs(DynamicPropertyRegistry registry) {
        registry.add(GameDataProperties.DOCS_DIR, () -> FixtureDocs.copyTo(docsDir).toString());
    }

    @LocalServerPort
    int port;

    private final HttpClient http = HttpClient.newHttpClient();

    private HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
    }

    @Test
    void lists_the_items() throws Exception {
        HttpResponse<String> response = send(request("/api/items"));

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("\"name\":\"Plastique\"");
    }

    @Test
    void plans_end_to_end() throws Exception {
        HttpResponse<String> response = send(request("/api/plans")
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(
                        "{\"targets\": [{\"itemId\": \"Desc_HeavyOilResidue_C\", \"ratePerMinute\": 20}]}")));

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("\"id\":\"recipe:Recipe_Plastic_C\"")
                .contains("\"sinkPointsPerMinute\":3000.0");
    }

    @Test
    void an_infeasible_plan_is_a_problem_detail_end_to_end() throws Exception {
        HttpResponse<String> response = send(request("/api/plans")
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(
                        "{\"targets\": [{\"itemId\": \"Desc_Rubber_C\", \"ratePerMinute\": 1}]}")));

        assertThat(response.statusCode()).isEqualTo(422);
        assertThat(response.headers().firstValue("Content-Type")).hasValueSatisfying(
                type -> assertThat(type).startsWith("application/problem+json"));
    }

    @Test
    void serves_the_openapi_spec_with_the_documented_contracts() throws Exception {
        HttpResponse<String> response = send(request("/v3/api-docs"));

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("/api/plans").contains("/api/items").contains("/api/alternate-recipes")
                .contains("outputs[0]").contains("m³/min").contains("recipe:").contains("/problems/infeasible-plan");
    }

    @Test
    void serves_the_swagger_ui() throws Exception {
        HttpResponse<String> response = http.send(request("/swagger-ui.html").build(),
                HttpResponse.BodyHandlers.ofString());

        // /swagger-ui.html redirige vers /swagger-ui/index.html.
        assertThat(response.statusCode()).isIn(200, 302);
    }

    @Test
    void accepts_a_cors_preflight_from_the_front() throws Exception {
        HttpResponse<String> response = send(preflight("http://localhost:4200"));

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Access-Control-Allow-Origin")).hasValue("http://localhost:4200");
        assertThat(response.headers().firstValue("Access-Control-Allow-Credentials")).isEmpty();
    }

    @Test
    void refuses_a_cors_preflight_from_another_origin() throws Exception {
        HttpResponse<String> response = send(preflight("http://evil.test"));

        assertThat(response.statusCode()).isEqualTo(403);
        assertThat(response.headers().firstValue("Access-Control-Allow-Origin")).isEmpty();
    }

    @Test
    void startup_fails_with_the_french_analysis_when_the_docs_dir_is_missing(CapturedOutput output) {
        Path missing = docsDir.resolve("absent");

        assertThatThrownBy(() -> new SpringApplicationBuilder(CopilotApplication.class)
                .web(WebApplicationType.NONE)
                .run("--" + GameDataProperties.DOCS_DIR + "=" + missing).close())
                .hasRootCauseMessage("Le dossier " + missing.toAbsolutePath() + " (propriété "
                        + GameDataProperties.DOCS_DIR + ") n'existe pas ou n'est pas un dossier.");
        assertThat(output).contains("APPLICATION FAILED TO START").contains("n'existe pas")
                .contains("SATISFACTORY_DOCS_DIR");
    }

    private HttpRequest.Builder preflight(String origin) {
        return request("/api/plans")
                .method("OPTIONS", HttpRequest.BodyPublishers.noBody())
                .header("Origin", origin)
                .header("Access-Control-Request-Method", "POST")
                .header("Access-Control-Request-Headers", "content-type");
    }
}
