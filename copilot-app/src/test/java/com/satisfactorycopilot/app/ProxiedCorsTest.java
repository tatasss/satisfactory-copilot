package com.satisfactorycopilot.app;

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
 * Configuration de l'image (D-54) : aucune origine CORS autorisée, le front ayant la même origine que l'API, et les
 * en-têtes {@code X-Forwarded-*} du reverse proxy pris en compte par Tomcat.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "copilot.cors.allowed-origins=",
        "server.forward-headers-strategy=native"})
class ProxiedCorsTest {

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
    void an_empty_origin_list_refuses_even_the_dev_front() throws Exception {
        HttpResponse<String> response = send(request("/api/plans")
                .method("OPTIONS", HttpRequest.BodyPublishers.noBody())
                .header("Origin", "http://localhost:4200")
                .header("Access-Control-Request-Method", "POST"));

        assertThat(response.statusCode()).isEqualTo(403);
    }

    @Test
    void a_same_origin_post_behind_an_https_proxy_is_accepted() throws Exception {
        // Le navigateur envoie Origin même en même origine ; Tomcat voit http://localhost:<port>, le proxy annonce
        // https://copilot.example.com.
        HttpResponse<String> response = send(plan("https://copilot.example.com")
                .header("X-Forwarded-Proto", "https")
                .header("X-Forwarded-Host", "copilot.example.com"));

        assertThat(response.statusCode()).isEqualTo(200);
    }

    @Test
    void the_same_post_without_the_proxy_headers_is_refused_as_cross_origin() throws Exception {
        assertThat(send(plan("https://copilot.example.com")).statusCode()).isEqualTo(403);
    }

    @Test
    void a_post_from_another_origin_behind_the_proxy_is_refused() throws Exception {
        HttpResponse<String> response = send(plan("https://ailleurs.example")
                .header("X-Forwarded-Proto", "https")
                .header("X-Forwarded-Host", "copilot.example.com"));

        assertThat(response.statusCode()).isEqualTo(403);
    }

    private HttpRequest.Builder plan(String origin) {
        return request("/api/plans").header("Origin", origin)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(
                        "{\"targets\": [{\"itemId\": \"Desc_HeavyOilResidue_C\", \"ratePerMinute\": 20}]}"));
    }
}
