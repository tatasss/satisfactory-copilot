package com.satisfactorycopilot.claude;

import com.satisfactorycopilot.application.assistant.ModelBlock;
import com.satisfactorycopilot.application.assistant.ModelMessage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import java.net.URI;
import java.time.Duration;
import java.util.List;

import static com.satisfactorycopilot.claude.TestRequests.KEY;
import static com.satisfactorycopilot.claude.TestRequests.model;
import static com.satisfactorycopilot.claude.TestRequests.request;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ClaudeRequestTest {

    private FakeAnthropic server;

    @BeforeEach
    void demarrer() {
        server = new FakeAnthropic();
    }

    @AfterEach
    void arreter() {
        server.close();
    }

    private JsonNode envoyer(com.satisfactorycopilot.application.assistant.ModelRequest request) {
        server.stream("texte.sse");
        model(server).stream(request, delta -> {
        });
        assertThat(server.received).hasSize(1);
        return server.received.getFirst().json();
    }

    @Test
    void poste_sur_v1_messages_avec_les_quatre_en_tetes_et_la_cle() {
        envoyer(request());

        FakeAnthropic.Received received = server.received.getFirst();
        assertThat(received.method()).isEqualTo("POST");
        assertThat(received.path()).isEqualTo("/v1/messages");
        assertThat(received.header("x-api-key")).isEqualTo(KEY);
        assertThat(received.header("anthropic-version")).isEqualTo("2023-06-01");
        assertThat(received.header("content-type")).isEqualTo("application/json");
        assertThat(received.header("accept")).isEqualTo("text/event-stream");
    }

    @Test
    void ignore_le_slash_final_de_l_url_de_base() {
        server.stream("texte.sse");
        new ClaudeLanguageModel(KEY, URI.create(server.url() + "/"), Duration.ofSeconds(2), Duration.ofSeconds(10))
                .stream(request(), delta -> {
                });

        assertThat(server.received.getFirst().path()).isEqualTo("/v1/messages");
    }

    @Test
    void ecrit_modele_plafond_flux_reflexion_adaptative_et_effort() {
        JsonNode body = envoyer(request());

        assertThat(body.path("model").asString()).isEqualTo("claude-sonnet-5-5");
        assertThat(body.path("max_tokens").asInt()).isEqualTo(8000);
        assertThat(body.path("stream").asBoolean()).isTrue();
        assertThat(body.path("thinking").toString()).isEqualTo("{\"type\":\"adaptive\"}");
        assertThat(body.path("output_config").toString()).isEqualTo("{\"effort\":\"medium\"}");
    }

    @Test
    void n_envoie_ni_temperature_ni_top_p_ni_top_k_ni_appel_d_outil_force() {
        JsonNode body = envoyer(request());

        assertThat(body.has("temperature")).isFalse();
        assertThat(body.has("top_p")).isFalse();
        assertThat(body.has("top_k")).isFalse();
        assertThat(body.path("tool_choice").path("type").asString()).isIn("auto", "none");
    }

    @Test
    void met_le_systeme_en_bloc_de_texte_avec_un_cache_ephemere() {
        JsonNode system = envoyer(request()).path("system");

        assertThat(system).hasSize(1);
        assertThat(system.get(0).path("type").asString()).isEqualTo("text");
        assertThat(system.get(0).path("text").asString()).isEqualTo("Tu es l'assistant de l'usine.");
        assertThat(system.get(0).path("cache_control").toString()).isEqualTo("{\"type\":\"ephemeral\"}");
    }

    @Test
    void declare_les_outils_dans_l_ordre_avec_leur_schema_en_objet_et_le_cache_sur_le_dernier_seulement() {
        JsonNode tools = envoyer(request()).path("tools");

        assertThat(tools).hasSize(2);
        assertThat(tools.get(0).path("name").asString()).isEqualTo("search_items");
        assertThat(tools.get(0).path("description").asString()).isEqualTo("Find items.");
        assertThat(tools.get(0).path("input_schema").isObject()).isTrue();
        assertThat(tools.get(0).path("input_schema").path("required").get(0).asString()).isEqualTo("query");
        assertThat(tools.get(0).has("cache_control")).isFalse();
        assertThat(tools.get(1).path("name").asString()).isEqualTo("plan_production");
        assertThat(tools.get(1).path("cache_control").toString()).isEqualTo("{\"type\":\"ephemeral\"}");
        // Seuls name, description, input_schema et cache_control : pas de titre ni de schéma de sortie.
        assertThat(tools.get(0).propertyNames()).containsExactlyInAnyOrder("name", "description", "input_schema");
    }

    @Test
    void pose_un_troisieme_cache_sur_le_dernier_bloc_du_dernier_message_seulement() {
        ModelMessage resultats = new ModelMessage(ModelMessage.Role.USER, List.of(
                new ModelBlock.ToolResult("toolu_1", "un", false), new ModelBlock.ToolResult("toolu_2", "deux", false)));
        JsonNode body = envoyer(request(ModelMessage.user("Combien ?"),
                new ModelMessage(ModelMessage.Role.ASSISTANT, List.of(new ModelBlock.Text("Je regarde."),
                        new ModelBlock.ToolUse("toolu_1", "search_items", "{}"),
                        new ModelBlock.ToolUse("toolu_2", "search_items", "{}"))),
                resultats));

        JsonNode messages = body.path("messages");
        assertThat(messages.get(0).path("content").get(0).has("cache_control")).isFalse();
        assertThat(messages.get(1).path("content").get(2).has("cache_control")).isFalse();
        assertThat(messages.get(2).path("content").get(0).has("cache_control")).isFalse();
        assertThat(messages.get(2).path("content").get(1).path("cache_control").toString())
                .isEqualTo("{\"type\":\"ephemeral\"}");
        // Système, dernier outil et dernier bloc : trois points de cache, quatre au plus permis.
        assertThat(body.toString().split("cache_control", -1).length - 1).isEqualTo(3);
    }

    @Test
    void met_le_cache_du_message_sur_la_question_quand_elle_est_seule() {
        JsonNode content = envoyer(request()).path("messages").get(0).path("content");

        assertThat(content.get(0).path("cache_control").toString()).isEqualTo("{\"type\":\"ephemeral\"}");
    }

    @Test
    void laisse_le_choix_d_outil_au_modele_quand_les_outils_sont_permis() {
        assertThat(envoyer(request(true)).path("tool_choice").toString()).isEqualTo("{\"type\":\"auto\"}");
    }

    @Test
    void coupe_les_outils_par_tool_choice_none_mais_les_declare_toujours_pour_garder_le_cache() {
        JsonNode body = envoyer(request(false));

        assertThat(body.path("tool_choice").toString()).isEqualTo("{\"type\":\"none\"}");
        assertThat(body.path("tools")).hasSize(2);
        assertThat(body.path("tools").get(1).has("cache_control")).isTrue();
    }

    @Test
    void envoie_un_objet_vide_pour_un_tool_use_dont_l_entree_n_est_pas_un_objet_json() {
        List<ModelBlock> blocs = new java.util.ArrayList<>();
        for (String illisible : new String[] {"{\"query\":", "[1]", "\"fer\"", "", null}) {
            blocs.add(new ModelBlock.ToolUse("toolu_1", "search_items", illisible));
        }
        ModelMessage assistant = new ModelMessage(ModelMessage.Role.ASSISTANT, blocs);

        JsonNode content = envoyer(request(ModelMessage.user("Combien ?"), assistant)).path("messages").get(1)
                .path("content");

        assertThat(content).hasSize(5);
        content.forEach(bloc -> assertThat(bloc.path("input").toString()).isEqualTo("{}"));
    }

    @Test
    void traduit_chaque_bloc_des_messages() {
        ModelMessage assistant = new ModelMessage(ModelMessage.Role.ASSISTANT, List.of(
                new ModelBlock.Opaque("{\"type\":\"thinking\",\"thinking\":\"hm\",\"signature\":\"SIG\"}"),
                new ModelBlock.Text("Je cherche."),
                new ModelBlock.ToolUse("toolu_1", "search_items", "{\"query\":\"fer\",\"limit\":3}")));
        ModelMessage results = new ModelMessage(ModelMessage.Role.USER, List.of(
                new ModelBlock.ToolResult("toolu_1", "{\"items\":[]}", false),
                new ModelBlock.ToolResult("toolu_2", "Item inconnu", true)));

        JsonNode messages = envoyer(request(ModelMessage.user("Combien ?"), assistant, results)).path("messages");

        assertThat(messages).hasSize(3);
        assertThat(messages.get(0).toString()).isEqualTo(
                "{\"role\":\"user\",\"content\":[{\"type\":\"text\",\"text\":\"Combien ?\"}]}");
        JsonNode reply = messages.get(1);
        assertThat(reply.path("role").asString()).isEqualTo("assistant");
        assertThat(reply.path("content").get(0).toString())
                .isEqualTo("{\"type\":\"thinking\",\"thinking\":\"hm\",\"signature\":\"SIG\"}");
        assertThat(reply.path("content").get(1).toString()).isEqualTo("{\"type\":\"text\",\"text\":\"Je cherche.\"}");
        // L'entrée de l'outil est un objet JSON, pas une chaîne.
        assertThat(reply.path("content").get(2).toString()).isEqualTo(
                "{\"type\":\"tool_use\",\"id\":\"toolu_1\",\"name\":\"search_items\",\"input\":{\"query\":\"fer\",\"limit\":3}}");
        assertThat(messages.get(2).path("role").asString()).isEqualTo("user");
        assertThat(messages.get(2).path("content").get(0).toString()).isEqualTo(
                "{\"type\":\"tool_result\",\"tool_use_id\":\"toolu_1\",\"content\":\"{\\\"items\\\":[]}\",\"is_error\":false}");
        assertThat(messages.get(2).path("content").get(1).path("is_error").asBoolean()).isTrue();
    }

    @Test
    void refuse_une_cle_vide_ou_illisible_sans_la_citer() {
        assertThatThrownBy(() -> new ClaudeLanguageModel("   ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ClaudeLanguageModel("sk-ant-secret\nsuite"))
                .isInstanceOf(IllegalArgumentException.class)
                .satisfies(e -> assertThat(e.getMessage()).doesNotContain("sk-ant-secret"));
    }

    @Test
    void ignore_les_espaces_autour_de_la_cle() {
        server.stream("texte.sse");
        new ClaudeLanguageModel("  " + KEY + "\n", server.url(), Duration.ofSeconds(2), Duration.ofSeconds(10))
                .stream(request(), delta -> {
                });

        assertThat(server.received.getFirst().header("x-api-key")).isEqualTo(KEY);
    }

    @Test
    void ne_montre_pas_la_cle_dans_son_texte() {
        assertThat(model(server).toString()).doesNotContain(KEY).contains("ClaudeLanguageModel");
    }
}
