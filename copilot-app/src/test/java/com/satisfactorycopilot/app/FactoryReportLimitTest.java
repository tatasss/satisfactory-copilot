package com.satisfactorycopilot.app;

import com.satisfactorycopilot.app.catalog.GameDataProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Limite de 16 Mo de {@code POST /api/factory-reports} sur un vrai serveur, corps par morceaux compris (D-121). Le `Content-Length` annoncé est couvert par `FactoryReportControllerTest` (Tomcat réel : le client ne peut pas annoncer 16 Mo sans les envoyer). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class FactoryReportLimitTest {

    @TempDir
    static Path docsDir;

    @DynamicPropertySource
    static void docs(DynamicPropertyRegistry registry) {
        registry.add(GameDataProperties.DOCS_DIR, () -> FixtureDocs.copyTo(docsDir).toString());
    }

    @LocalServerPort
    int port;

    private HttpResponse<String> post(HttpRequest.BodyPublisher body) throws Exception {
        return HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/factory-reports"))
                        .header("Content-Type", "application/json").POST(body).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private static final byte[] HEAD = "{\"schematicIds\": [], \"machines\": []".getBytes(StandardCharsets.UTF_8);

    /** Un relevé vide suivi de {@code padding} espaces, produit à la volée : rien de 16 Mo n'est tenu en mémoire. */
    private static InputStream body(long padding) {
        byte[] head = HEAD;
        return new InputStream() {
            private long position;

            @Override
            public int read() {
                long total = head.length + padding + 1;
                if (position >= total) {
                    return -1;
                }
                long at = position++;
                return at < head.length ? head[(int) at] : at == total - 1 ? '}' : ' ';
            }

            @Override
            public int read(byte[] buffer, int offset, int length) throws IOException {
                int count = 0;
                while (count < length) {
                    int next = read();
                    if (next < 0) {
                        break;
                    }
                    buffer[offset + count++] = (byte) next;
                }
                return count == 0 && length > 0 ? -1 : count;
            }
        };
    }

    private static final long LIMIT = 16L * 1024 * 1024;

    @Test
    void a_chunked_body_above_16_mb_is_a_413_problem() throws Exception {
        HttpResponse<String> response = post(HttpRequest.BodyPublishers.ofInputStream(() -> body(LIMIT + 10)));

        assertThat(response.statusCode()).isEqualTo(413);
        assertThat(response.body()).contains("/problems/payload-too-large");
    }

    @Test
    void a_small_chunked_body_is_accepted() throws Exception {
        HttpResponse<String> response = post(HttpRequest.BodyPublishers.ofInputStream(() -> body(10)));

        assertThat(response.statusCode()).isEqualTo(200);
    }

    @Test
    void a_chunked_body_just_under_16_mb_is_still_read() throws Exception {
        HttpResponse<String> response = post(HttpRequest.BodyPublishers.ofInputStream(() -> body(LIMIT - 100)));

        assertThat(response.statusCode()).isEqualTo(200);
    }
}
