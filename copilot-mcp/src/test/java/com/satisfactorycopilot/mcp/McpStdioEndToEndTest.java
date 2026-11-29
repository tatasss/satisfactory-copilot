package com.satisfactorycopilot.mcp;

import com.satisfactorycopilot.application.FixtureCatalog;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Le serveur lancé comme le ferait un client MCP : un sous-processus Java avec la fixture, à qui l'on parle en
 * JSON-RPC sur ses flux (D-61, D-65). Vérifie aussi que stdout ne porte que le protocole.
 */
class McpStdioEndToEndTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @TempDir
    Path docs;

    private Process process;
    private BufferedReader stdout;
    private final List<String> lines = new ArrayList<>();
    private int nextId = 1;

    @AfterEach
    void stop() {
        if (process != null) {
            process.destroyForcibly();
        }
    }

    private Process start(Map<String, String> env) throws IOException {
        String java = ProcessHandle.current().info().command().orElse("java");
        ProcessBuilder builder = new ProcessBuilder(java, "-cp", System.getProperty("java.class.path"),
                McpMain.class.getName());
        builder.environment().remove(McpMain.DOCS_DIR);
        builder.environment().remove(McpMain.LOCALE);
        builder.environment().putAll(env);
        return builder.start();
    }

    private void startServer() throws IOException {
        FixtureCatalog.copyTo(docs);
        process = start(Map.of(McpMain.DOCS_DIR, docs.toString()));
        stdout = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
        // stderr est vidé en tâche de fond, sinon un tampon plein bloquerait le serveur.
        Thread.ofVirtual().start(() -> {
            try {
                process.getErrorStream().transferTo(OutputStream.nullOutputStream());
            } catch (IOException ignored) {
                // processus arrêté
            }
        });
        JsonNode init = request("initialize", Map.of("protocolVersion", "2025-06-18", "capabilities", Map.of(),
                "clientInfo", Map.of("name", "test", "version", "0")));
        assertThat(init.path("result").path("serverInfo").path("name").asString()).isEqualTo("satisfactory-copilot");
        send(Map.of("jsonrpc", "2.0", "method", "notifications/initialized"));
    }

    private void send(Map<String, Object> message) throws IOException {
        OutputStream in = process.getOutputStream();
        in.write((JSON.writeValueAsString(message) + "\n").getBytes(StandardCharsets.UTF_8));
        in.flush();
    }

    private JsonNode request(String method, Map<String, Object> params) throws IOException {
        int id = nextId++;
        send(Map.of("jsonrpc", "2.0", "id", id, "method", method, "params", params));
        while (true) {
            String line = stdout.readLine();
            assertThat(line).as("réponse à " + method).isNotNull();
            lines.add(line);
            JsonNode message = JSON.readTree(line);
            if (message.path("id").asInt(-1) == id) {
                return message;
            }
        }
    }

    private JsonNode call(String tool, Map<String, Object> arguments) throws IOException {
        return request("tools/call", Map.of("name", tool, "arguments", arguments)).path("result");
    }

    @Test
    void a_client_lists_the_tools_and_calls_each_one() throws Exception {
        startServer();

        JsonNode tools = request("tools/list", Map.of()).path("result").path("tools");
        assertThat(tools.valueStream().map(t -> t.path("name").asString()))
                .containsExactly("search_items", "list_alternate_recipes", "list_mam_research", "plan_production");
        assertThat(tools.valueStream()).allSatisfy(tool -> {
            assertThat(tool.path("inputSchema").path("type").asString()).isEqualTo("object");
            assertThat(tool.path("outputSchema").path("type").asString()).isEqualTo("object");
        });

        JsonNode search = call("search_items", Map.of("query", "petrole"));
        assertThat(search.path("isError").asBoolean()).isFalse();
        assertThat(search.path("structuredContent").path("items").get(0).path("name").asString())
                .isEqualTo("Pétrole brut");

        JsonNode alternates = call("list_alternate_recipes", Map.of("itemId", "Desc_Plastic_C"));
        assertThat(alternates.path("structuredContent").path("recipes").size()).isEqualTo(1);

        JsonNode research = call("list_mam_research", Map.of());
        assertThat(research.path("structuredContent").path("trees").get(0).path("name").asString())
                .isEqualTo("Soufre");

        JsonNode plan = call("plan_production", Map.of("targets",
                List.of(Map.of("itemId", "Desc_HeavyOilResidue_C", "ratePerMinute", 20))));
        assertThat(plan.path("isError").asBoolean()).isFalse();
        assertThat(plan.path("structuredContent").path("status").asString()).isEqualTo("OPTIMAL");
        assertThat(JSON.readTree(plan.path("content").get(0).path("text").asString()))
                .isEqualTo(plan.path("structuredContent"));

        JsonNode partial = call("plan_production", Map.of(
                "targets", List.of(Map.of("itemId", "Desc_HeavyOilResidue_C", "ratePerMinute", 20)),
                "resourceLimits", List.of(Map.of("itemId", "Desc_LiquidOil_C", "ratePerMinute", 1))));
        assertThat(partial.path("structuredContent").path("status").asString()).isEqualTo("PARTIAL");

        JsonNode invalid = call("plan_production", Map.of(
                "targets", List.of(Map.of("itemId", "Desc_HeavyOilResidue_C", "ratePerMinute", 20)),
                "resourceLimits", List.of(Map.of("itemId", "Desc_Water_C", "ratePerMinute", 10))));
        assertThat(invalid.path("isError").asBoolean()).isTrue();
        assertThat(invalid.path("content").get(0).path("text").asString()).contains("Eau (Desc_Water_C) n'a pas de plafond : son extraction est une recette");

        // D-61 : rien d'autre que du JSON-RPC sur stdout.
        assertThat(lines).allSatisfy(line ->
                assertThat(JSON.readTree(line).path("jsonrpc").asString()).isEqualTo("2.0"));
    }

    @Test
    void out_of_schema_arguments_get_the_french_field_errors_not_the_sdk_ones() throws Exception {
        startServer();

        JsonNode outOfRange = call("plan_production", Map.of(
                "targets", List.of(Map.of("itemId", "Desc_HeavyOilResidue_C", "ratePerMinute", 20)), "tier", 10));
        JsonNode wrongType = call("plan_production", Map.of(
                "targets", List.of(Map.of("itemId", "Desc_HeavyOilResidue_C", "ratePerMinute", "vingt"))));

        assertThat(outOfRange.path("isError").asBoolean()).isTrue();
        assertThat(outOfRange.path("content").get(0).path("text").asString())
                .isEqualTo("Requête invalide :\n- tier : doit être un entier entre 0 et 9, reçu 10");
        assertThat(wrongType.path("content").get(0).path("text").asString())
                .isEqualTo("Requête invalide :\n- targets[0].ratePerMinute : doit être un nombre");
    }

    @Test
    void the_server_stops_when_the_client_closes_stdin() throws Exception {
        startServer();

        process.getOutputStream().close();

        assertThat(process.waitFor(20, TimeUnit.SECONDS)).isTrue();
        assertThat(process.exitValue()).isZero();
    }

    @Test
    void without_the_docs_directory_it_explains_the_fix_in_french_and_writes_nothing_on_stdout() throws Exception {
        process = start(Map.of());

        assertThat(process.waitFor(20, TimeUnit.SECONDS)).isTrue();
        assertThat(process.exitValue()).isEqualTo(1);
        assertThat(new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8)).isEmpty();
        assertThat(new String(process.getErrorStream().readAllBytes(), StandardCharsets.UTF_8))
                .contains("ne peut pas démarrer")
                .contains("variable d'environnement SATISFACTORY_DOCS_DIR est vide")
                .contains("Correction : Définir SATISFACTORY_DOCS_DIR");
    }
}
