package com.satisfactorycopilot.app.web;

import com.satisfactorycopilot.app.FixtureDocs;
import com.satisfactorycopilot.app.catalog.GameDataProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Front Angular servi par {@code copilot-app} dans l'image (D-52) : les ressources statiques viennent ici d'un
 * {@code index.html} et d'un {@code app.js} de test, comme le front buildé dans {@code /app/static/}.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.web.resources.static-locations=classpath:/spa-test/")
class SpaFallbackTest {

    private static final String INDEX = "<app-root>front de test</app-root>";

    @TempDir
    static Path docsDir;

    @DynamicPropertySource
    static void docs(DynamicPropertyRegistry registry) {
        registry.add(GameDataProperties.DOCS_DIR, () -> FixtureDocs.copyTo(docsDir).toString());
    }

    @LocalServerPort
    int port;

    private final HttpClient http = HttpClient.newHttpClient();

    private HttpResponse<String> get(String path) throws Exception {
        return http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void the_root_serves_the_front() throws Exception {
        HttpResponse<String> response = get("/");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains(INDEX);
    }

    @Test
    void a_path_without_extension_serves_the_front_so_angular_can_route_it() throws Exception {
        for (String path : new String[] {"/xyz", "/a/b/c"}) {
            HttpResponse<String> response = get(path);

            assertThat(response.statusCode()).as(path).isEqualTo(200);
            assertThat(response.body()).as(path).contains(INDEX);
        }
    }

    @Test
    void a_static_file_is_served_and_a_missing_one_answers_404_instead_of_the_front() throws Exception {
        HttpResponse<String> script = get("/app.js");
        assertThat(script.statusCode()).isEqualTo(200);
        assertThat(script.body()).contains("script de test");

        for (String path : new String[] {"/absent.js", "/assets/absent.js"}) {
            HttpResponse<String> response = get(path);

            assertThat(response.statusCode()).as(path).isEqualTo(404);
            assertThat(response.body()).as(path).doesNotContain(INDEX);
        }
    }

    @Test
    void an_unknown_api_or_actuator_path_keeps_its_404_problem_instead_of_the_front() throws Exception {
        for (String path : new String[] {"/api/inconnu", "/api", "/actuator/inconnu", "/v3/api-docs/inconnu",
                "/swagger-ui/inconnu"}) {
            HttpResponse<String> response = get(path);

            assertThat(response.statusCode()).as(path).isEqualTo(404);
            assertThat(response.body()).as(path).doesNotContain(INDEX);
        }
        assertThat(get("/api/inconnu").headers().firstValue("Content-Type")).hasValue("application/problem+json");
    }

    @Test
    void a_backend_prefix_in_another_case_keeps_its_404_too() throws Exception {
        for (String path : new String[] {"/API/items", "/Actuator/health", "/Swagger-UI/x"}) {
            HttpResponse<String> response = get(path);

            assertThat(response.statusCode()).as(path).isEqualTo(404);
            assertThat(response.body()).as(path).doesNotContain(INDEX);
        }
    }

    @Test
    void the_api_the_health_and_the_documentation_are_still_served() throws Exception {
        for (String path : new String[] {"/api/items", "/actuator/health", "/v3/api-docs", "/swagger-ui/index.html"}) {
            HttpResponse<String> response = get(path);

            assertThat(response.statusCode()).as(path).isEqualTo(200);
            assertThat(response.body()).as(path).doesNotContain(INDEX);
        }
    }

    @Test
    void the_front_is_revalidated_on_every_load_so_a_redeploy_never_serves_a_stale_index() throws Exception {
        // Un index.html gardé en cache par heuristique (Last-Modified seul) pointerait vers des fichiers hachés
        // disparus après un redéploiement.
        for (String path : new String[] {"/", "/xyz", "/app.js"}) {
            assertThat(get(path).headers().firstValue("Cache-Control")).as(path).hasValue("no-cache");
        }
    }

    @Test
    void a_post_on_a_front_path_does_not_serve_the_front() throws Exception {
        HttpResponse<String> response = http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/xyz"))
                .POST(HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isIn(404, 405);
        assertThat(response.body()).doesNotContain(INDEX);
    }
}
