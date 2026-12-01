package com.satisfactorycopilot.app.api;

import com.satisfactorycopilot.app.FixtureDocs;
import com.satisfactorycopilot.app.assistant.AssistantFixtures;
import com.satisfactorycopilot.app.catalog.GameDataProperties;
import com.satisfactorycopilot.application.assistant.LanguageModel;
import com.satisfactorycopilot.application.assistant.ModelBlock;
import com.satisfactorycopilot.application.assistant.ModelException;
import com.satisfactorycopilot.application.assistant.ModelListener;
import com.satisfactorycopilot.application.assistant.ModelReply;
import com.satisfactorycopilot.application.assistant.ModelRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** GET /api/assistant et POST /api/assistant/messages sur un vrai serveur, modèle doublé (D-126 à D-138). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AssistantControllerTest {

    static final String KEY = "sk-ant-cle-de-test-secrete";

    @TempDir
    static Path docsDir;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add(GameDataProperties.DOCS_DIR, () -> FixtureDocs.copyTo(docsDir).toString());
        registry.add("copilot.assistant.api-key", () -> KEY);
        registry.add("copilot.assistant.model", () -> "");
        registry.add("copilot.assistant.effort", () -> "  ");
    }

    @LocalServerPort
    int port;

    @MockitoBean
    LanguageModel model;

    private HttpResponse<String> get(String path) throws Exception {
        return HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(String body, String accept) throws Exception {
        return post(HttpRequest.BodyPublishers.ofString(body), accept);
    }

    private HttpResponse<String> post(HttpRequest.BodyPublisher body, String accept) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port
                + "/api/assistant/messages")).header("Content-Type", "application/json").POST(body);
        if (accept != null) {
            request.header("Accept", accept);
        }
        return HttpClient.newHttpClient().send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    /** Un événement du flux SSE : son nom et ses données JSON. */
    private record Event(String name, JsonNode data) {
    }

    private static List<Event> events(String body) {
        List<Event> events = new ArrayList<>();
        for (String block : body.replace("\r\n", "\n").split("\n\n")) {
            String name = null;
            String data = null;
            for (String line : block.split("\n")) {
                if (line.startsWith("event:")) {
                    name = line.substring(6).strip();
                } else if (line.startsWith("data:")) {
                    data = line.substring(5).strip();
                }
            }
            if (name != null) {
                events.add(new Event(name, JsonMapper.shared().readTree(data)));
            }
        }
        return events;
    }

    private static JsonNode problem(HttpResponse<String> response) {
        return JsonMapper.shared().readTree(response.body());
    }

    @Test
    void the_status_gives_the_defaults_the_models_and_the_limits_but_never_the_key() throws Exception {
        HttpResponse<String> response = get("/api/assistant");

        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode status = JsonMapper.shared().readTree(response.body());
        assertThat(status.get("available").asBoolean()).isTrue();
        assertThat(status.get("defaultModel").asString()).isEqualTo("claude-sonnet-5-5");
        assertThat(status.get("defaultEffort").asString()).isEqualTo("medium");
        assertThat(status.get("models")).hasSize(3);
        assertThat(status.get("models").get(0).get("id").asString()).isEqualTo("claude-haiku-5-5");
        assertThat(status.get("models").get(0).get("name").asString()).isEqualTo("Haiku 5.5");
        assertThat(status.get("efforts")).extracting(JsonNode::asString)
                .containsExactly("low", "medium", "high", "xhigh", "max");
        assertThat(status.get("maxExchanges").asInt()).isEqualTo(20);
        assertThat(status.get("maxQuestionLength").asInt()).isEqualTo(2000);
        assertThat(response.body()).doesNotContain(KEY).doesNotContain("sk-ant");
    }

    @Test
    void the_key_is_in_no_actuator_endpoint() throws Exception {
        for (String path : List.of("/actuator/env", "/actuator/configprops", "/actuator/beans", "/actuator")) {
            assertThat(get(path).body()).as(path).doesNotContain(KEY);
        }
        assertThat(get("/actuator/env").statusCode()).isEqualTo(404);
    }

    @Test
    void a_question_streams_text_then_tool_then_text_then_done_with_the_cumulated_usage() throws Exception {
        ModelBlock.ToolUse call = new ModelBlock.ToolUse("t1", "search_items", "{\"query\": \"plastique\"}");
        when(model.stream(any(ModelRequest.class), any(ModelListener.class))).thenAnswer(invocation -> {
            ((ModelListener) invocation.getArgument(1)).text("Je cherche. ");
            return new ModelReply(List.of(new ModelBlock.Text("Je cherche. "), call), ModelReply.Stop.TOOL_USE,
                    new ModelReply.Usage(100, 10, 5, 20));
        }).thenAnswer(invocation -> {
            ModelListener listener = invocation.getArgument(1);
            listener.text("Voici ");
            listener.text("la réponse.");
            return new ModelReply(List.of(new ModelBlock.Text("Voici la réponse.")), ModelReply.Stop.END,
                    new ModelReply.Usage(200, 20, 0, 30));
        });

        HttpResponse<String> response = post(AssistantFixtures.requestJson("Pourquoi manque-t-il du plastique ?"),
                "text/event-stream");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Content-Type")).hasValueSatisfying(
                type -> assertThat(type).startsWith("text/event-stream"));
        assertThat(response.headers().firstValue("X-Accel-Buffering")).hasValue("no");
        List<Event> events = events(response.body());
        assertThat(events).extracting(Event::name).containsExactly("text", "tool", "text", "text", "text", "done");
        assertThat(events.get(0).data().get("delta").asString()).isEqualTo("Je cherche. ");
        assertThat(events.get(1).data().get("name").asString()).isEqualTo("search_items");
        assertThat(events.get(1).data().get("label").asString()).isEqualTo("Recherche d'items…");
        // Le texte du second appel est précédé d'un saut de paragraphe : « Je cherche. » et « Voici » ne se collent pas.
        assertThat(events.get(2).data().get("delta").asString()).isEqualTo(String.valueOf((char) 10).repeat(2));
        JsonNode done = events.get(5).data();
        assertThat(done.get("model").asString()).isEqualTo("claude-sonnet-5-5");
        assertThat(done.get("toolCalls").asInt()).isEqualTo(1);
        assertThat(done.get("stop").asString()).isEqualTo("END");
        assertThat(done.get("usage").get("input").asLong()).isEqualTo(300);
        assertThat(done.get("usage").get("cacheRead").asLong()).isEqualTo(30);
        assertThat(done.get("usage").get("cacheWrite").asLong()).isEqualTo(5);
        assertThat(done.get("usage").get("output").asLong()).isEqualTo(50);
        assertThat(response.body()).doesNotContain(KEY);
    }

    @Test
    void the_chosen_model_and_effort_reach_the_model_and_a_refusal_is_reported_in_done() throws Exception {
        when(model.stream(any(ModelRequest.class), any(ModelListener.class))).thenReturn(
                new ModelReply(List.of(), ModelReply.Stop.REFUSAL, ModelReply.Usage.ZERO));

        HttpResponse<String> response = post("{\"report\": " + AssistantFixtures.reportJson(List.of(), List.of())
                + ", \"question\": \"Bonjour\", \"model\": \"claude-opus-5-5\", \"effort\": \"high\"}", null);

        List<Event> events = events(response.body());
        assertThat(events).extracting(Event::name).containsExactly("done");
        assertThat(events.getFirst().data().get("stop").asString()).isEqualTo("REFUSAL");
        ArgumentCaptor<ModelRequest> request = ArgumentCaptor.forClass(ModelRequest.class);
        verify(model).stream(request.capture(), any(ModelListener.class));
        assertThat(request.getValue().model()).isEqualTo("claude-opus-5-5");
        assertThat(request.getValue().effort()).isEqualTo("high");
    }

    @Test
    void a_provider_error_becomes_an_error_event_with_its_type_and_the_stream_ends() throws Exception {
        when(model.stream(any(ModelRequest.class), any(ModelListener.class)))
                .thenThrow(new ModelException(ModelException.Kind.RATE_LIMITED, "429 secret", 12, null));

        HttpResponse<String> response = post(AssistantFixtures.requestJson("Bonjour"), "text/event-stream");

        assertThat(response.statusCode()).isEqualTo(200);
        List<Event> events = events(response.body());
        assertThat(events).extracting(Event::name).containsExactly("error");
        JsonNode error = events.getFirst().data();
        assertThat(error.get("type").asString()).isEqualTo("/problems/assistant-rate-limited");
        assertThat(error.get("detail").asString()).isEqualTo("Trop de demandes. Réessayez dans 12 s.");
        assertThat(error.get("retryAfter").asInt()).isEqualTo(12);
        assertThat(error.get("retryable").asBoolean()).isTrue();
        assertThat(response.body()).doesNotContain("secret");
    }

    @Test
    void an_error_after_some_text_keeps_the_text_then_sends_the_error() throws Exception {
        when(model.stream(any(ModelRequest.class), any(ModelListener.class))).thenAnswer(invocation -> {
            ((ModelListener) invocation.getArgument(1)).text("Début");
            throw new ModelException(ModelException.Kind.UNREACHABLE, "coupé");
        });

        List<Event> events = events(post(AssistantFixtures.requestJson("Bonjour"), null).body());

        assertThat(events).extracting(Event::name).containsExactly("text", "error");
        assertThat(events.get(1).data().get("type").asString()).isEqualTo("/problems/assistant-unreachable");
    }

    @Test
    void an_unexpected_exception_is_a_generic_internal_error_event_without_its_message() throws Exception {
        when(model.stream(any(ModelRequest.class), any(ModelListener.class)))
                .thenThrow(new IllegalStateException("détail interne confidentiel"));

        HttpResponse<String> response = post(AssistantFixtures.requestJson("Bonjour"), null);

        List<Event> events = events(response.body());
        assertThat(events).extracting(Event::name).containsExactly("error");
        assertThat(events.getFirst().data().get("type").asString()).isEqualTo("/problems/internal-error");
        assertThat(events.getFirst().data().get("detail").asString()).isEqualTo("Erreur interne du serveur.");
        assertThat(response.body()).doesNotContain("confidentiel");
    }

    @Test
    void a_model_outside_the_list_is_a_400_even_when_the_client_only_accepts_event_stream() throws Exception {
        HttpResponse<String> response = post("{\"report\": " + AssistantFixtures.reportJson(List.of(), List.of())
                + ", \"question\": \"Bonjour\", \"model\": \"gpt-9\"}", "text/event-stream");

        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(response.headers().firstValue("Content-Type")).hasValueSatisfying(
                type -> assertThat(type).startsWith("application/problem+json"));
        JsonNode problem = problem(response);
        assertThat(problem.get("type").asString()).isEqualTo("/problems/invalid-request");
        assertThat(problem.get("errors").get(0).get("field").asString()).isEqualTo("model");
    }

    @Test
    void a_blank_or_too_long_question_is_a_400_with_its_field() throws Exception {
        HttpResponse<String> blank = post(AssistantFixtures.requestJson("   "), null);
        HttpResponse<String> tooLong = post(AssistantFixtures.requestJson("x".repeat(2001)), null);

        assertThat(blank.statusCode()).isEqualTo(400);
        assertThat(problem(blank).get("errors").get(0).get("field").asString()).isEqualTo("question");
        assertThat(tooLong.statusCode()).isEqualTo(400);
        assertThat(problem(tooLong).get("errors").get(0).get("message").asString()).contains("2000");
    }

    @Test
    void a_malformed_body_and_an_incomplete_report_are_400_invalid_request() throws Exception {
        HttpResponse<String> malformed = post("{\"report\": ", null);
        HttpResponse<String> incomplete = post("{\"report\": {}, \"question\": \"Bonjour\"}", null);

        assertThat(malformed.statusCode()).isEqualTo(400);
        assertThat(problem(malformed).get("type").asString()).isEqualTo("/problems/invalid-request");
        assertThat(incomplete.statusCode()).isEqualTo(400);
        assertThat(problem(incomplete).get("errors")).extracting(error -> error.get("field").asString())
                .contains("report.balance", "report.power", "report.progress");
    }

    @Test
    void a_history_that_leaves_no_room_for_the_question_is_a_400_conversation_too_long() throws Exception {
        String exchange = "{\"question\": \"q\", \"answer\": \"r\"}";
        String exchanges = String.join(", ", java.util.Collections.nCopies(20, exchange));

        HttpResponse<String> response = post("{\"report\": " + AssistantFixtures.reportJson(List.of(), List.of())
                + ", \"history\": [" + exchanges + "], \"question\": \"Bonjour\"}", null);

        assertThat(response.statusCode()).isEqualTo(400);
        JsonNode problem = problem(response);
        assertThat(problem.get("type").asString()).isEqualTo("/problems/conversation-too-long");
        assertThat(problem.get("detail").asString()).contains("Conversation trop longue");
        verifyNoInteractions(model);
    }

    @Test
    void a_chunked_body_above_16_mb_is_a_413_and_the_model_is_not_called() throws Exception {
        long padding = 16L * 1024 * 1024 + 10;
        byte[] head = "{\"question\": \"Bonjour\", \"report\": {}".getBytes(StandardCharsets.UTF_8);
        InputStream body = new InputStream() {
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

        HttpResponse<String> response = post(HttpRequest.BodyPublishers.ofInputStream(() -> body), null);

        assertThat(response.statusCode()).isEqualTo(413);
        assertThat(problem(response).get("type").asString()).isEqualTo("/problems/payload-too-large");
        assertThat(problem(response).get("detail").asString()).isEqualTo("La question à l'assistant dépasse 16 Mo.");
        verifyNoInteractions(model);
    }
}
