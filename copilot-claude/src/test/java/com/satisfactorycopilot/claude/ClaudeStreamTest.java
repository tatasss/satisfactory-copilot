package com.satisfactorycopilot.claude;

import com.satisfactorycopilot.application.assistant.ModelBlock;
import com.satisfactorycopilot.application.assistant.ModelException;
import com.satisfactorycopilot.application.assistant.ModelListener;
import com.satisfactorycopilot.application.assistant.ModelMessage;
import com.satisfactorycopilot.application.assistant.ModelReply;
import com.satisfactorycopilot.application.assistant.ModelRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.JsonNode;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static com.satisfactorycopilot.claude.TestRequests.model;
import static com.satisfactorycopilot.claude.TestRequests.request;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ClaudeStreamTest {

    private FakeAnthropic server;
    private final List<String> deltas = new ArrayList<>();

    @BeforeEach
    void demarrer() {
        server = new FakeAnthropic();
    }

    @AfterEach
    void arreter() {
        server.close();
    }

    private ModelReply appeler() {
        return model(server).stream(request(), deltas::add);
    }

    /** Un flux minimal : un texte puis la raison d'arrêt donnée. */
    private static String flux(String stopReason) {
        return """
                event: message_start
                data: {"type":"message_start","message":{"usage":{"input_tokens":5,"output_tokens":1}}}

                event: content_block_start
                data: {"type":"content_block_start","index":0,"content_block":{"type":"text","text":""}}

                event: content_block_delta
                data: {"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"x"}}

                event: content_block_stop
                data: {"type":"content_block_stop","index":0}

                event: message_delta
                data: {"type":"message_delta","delta":{"stop_reason":"%s"},"usage":{"output_tokens":4}}

                event: message_stop
                data: {"type":"message_stop"}

                """.formatted(stopReason);
    }

    @Test
    void remet_le_texte_a_l_ecouteur_au_fil_de_l_eau_dans_l_ordre() {
        server.stream("texte.sse");

        ModelReply reply = appeler();

        assertThat(deltas).containsExactly("Bonjour", ", l'usine ", "à 100 % ", "– 🏭.");
        assertThat(reply.blocks()).containsExactly(new ModelBlock.Text("Bonjour, l'usine à 100 % – 🏭."));
        assertThat(reply.stop()).isEqualTo(ModelReply.Stop.END);
    }

    @Test
    void remet_le_texte_avant_la_fin_du_flux() {
        // Le faux serveur se tait après le premier delta : le texte est déjà parti quand le silence fait échouer.
        server.streamThenSilence("""
                event: content_block_start
                data: {"type":"content_block_start","index":0,"content_block":{"type":"text","text":""}}

                event: content_block_delta
                data: {"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"déjà là"}}

                """);

        assertThatThrownBy(() -> model(server, Duration.ofMillis(300)).stream(request(), deltas::add))
                .isInstanceOf(ModelException.class);

        assertThat(deltas).containsExactly("déjà là");
    }

    @Test
    void lit_aussi_un_flux_aux_fins_de_ligne_windows() {
        server.streamText(FakeAnthropic.resource("texte.sse").replace("\n", "\r\n"));

        ModelReply reply = appeler();

        assertThat(reply.blocks()).containsExactly(new ModelBlock.Text("Bonjour, l'usine à 100 % – 🏭."));
    }

    @Test
    void ignore_ping_commentaires_et_evenements_inconnus() {
        server.streamText(": un commentaire\n\nevent: nouveaute\ndata: {\"type\":\"nouveaute\"}\n\n" + flux("end_turn"));

        assertThat(appeler().blocks()).containsExactly(new ModelBlock.Text("x"));
    }

    /** Garde dans l'ordre ce que l'écouteur reçoit : le texte, le début d'un bloc de texte (« bloc ») et « vivant ». */
    private static final class Evenements implements ModelListener {
        final List<String> recus = new ArrayList<>();

        @Override
        public void text(String delta) {
            recus.add(delta);
        }

        @Override
        public void textBlockStart() {
            recus.add("bloc");
        }

        @Override
        public void alive() {
            recus.add("vivant");
        }
    }

    @Test
    void signale_que_le_flux_est_vivant_sur_reflexion_signature_et_arguments_d_outil_et_le_debut_de_chaque_bloc_de_texte() {
        server.stream("reflexion.sse");
        Evenements evenements = new Evenements();

        model(server).stream(request(), evenements);

        assertThat(evenements.recus).containsExactly("vivant", "vivant", "vivant", "bloc", "Je cherche le fer.",
                "vivant");
    }

    @Test
    void signale_que_le_flux_est_vivant_sur_un_ping() {
        server.streamText("event: ping\ndata: {\"type\": \"ping\"}\n\n" + flux("end_turn"));
        Evenements evenements = new Evenements();

        model(server).stream(request(), evenements);

        assertThat(evenements.recus).containsExactly("vivant", "bloc", "x");
    }

    @Test
    void ferme_le_flux_quand_l_ecouteur_leve_une_exception_sur_vivant() {
        server.stream("reflexion.sse");
        ModelListener parti = new ModelListener() {
            @Override
            public void text(String delta) {
            }

            @Override
            public void alive() {
                throw new IllegalStateException("client parti");
            }
        };

        assertThatThrownBy(() -> model(server).stream(request(), parti)).isInstanceOf(IllegalStateException.class)
                .hasMessage("client parti");
    }

    @Test
    void assemble_un_appel_d_outil_depuis_plusieurs_input_json_delta() {
        server.stream("outil.sse");

        ModelReply reply = appeler();

        assertThat(reply.blocks()).containsExactly(
                new ModelBlock.Text("Je cherche."),
                new ModelBlock.ToolUse("toolu_01SearchCiment", "search_items", "{\"query\": \"ciment\", \"limit\": 3}"),
                // Aucun delta : un objet vide, jamais une chaîne vide.
                new ModelBlock.ToolUse("toolu_02Alternates", "list_alternate_recipes", "{}"));
        assertThat(reply.stop()).isEqualTo(ModelReply.Stop.TOOL_USE);
        assertThat(deltas).containsExactly("Je cherche.");
    }

    @Test
    void restitue_reflexion_et_blocs_inconnus_en_opaque_exact_dans_l_ordre() {
        server.stream("reflexion.sse");

        ModelReply reply = appeler();

        assertThat(reply.blocks()).hasSize(5);
        assertThat(json(reply.blocks().get(0))).isEqualTo(Json.MAPPER.readTree("""
                {"type":"thinking","thinking":"Je dois d'abord chercher l'item.\\n",
                 "signature":"EqQBCgIYAhIM1gbcDa9GJwZA2b3hGgxBzlrZe2WAm0P8O5FJFMfLkkpDKwFEnPAgVuj5E4BCbQ=="}"""));
        assertThat(json(reply.blocks().get(1))).isEqualTo(Json.MAPPER.readTree("""
                {"type":"redacted_thinking","data":"EmwKAhgBEgy3va3pzix/LafPsn4aDFIT2Xlxh0L5L8rLVyIwxtE3rAFBa8cr3qpPkNRj2YfWXGmKDxH4mPnZ5sQ7vB9URj2pOvyXLlf3pEAgYgBRtQ=="}"""));
        assertThat(json(reply.blocks().get(2))).isEqualTo(Json.MAPPER.readTree(
                "{\"type\":\"bloc_futur\",\"charge\":{\"a\":1,\"b\":[true,null]}}"));
        assertThat(reply.blocks().get(3)).isEqualTo(new ModelBlock.Text("Je cherche le fer."));
        assertThat(reply.blocks().get(4))
                .isEqualTo(new ModelBlock.ToolUse("toolu_03SearchFer", "search_items", "{\"query\":\"fer\"}"));
        // La réflexion n'est jamais montrée à l'utilisateur.
        assertThat(deltas).containsExactly("Je cherche le fer.");
    }

    @Test
    void rejoue_la_reflexion_a_l_identique_dans_la_requete_suivante() {
        server.stream("reflexion.sse").stream("texte.sse");
        ModelReply first = appeler();
        ModelMessage assistant = new ModelMessage(ModelMessage.Role.ASSISTANT, first.blocks());
        ModelMessage results = new ModelMessage(ModelMessage.Role.USER,
                List.of(new ModelBlock.ToolResult("toolu_03SearchFer", "{\"items\":[]}", false)));

        ModelRequest second = request(ModelMessage.user("Combien de fer ?"), assistant, results);
        model(server).stream(second, delta -> {
        });

        JsonNode replayed = server.received.get(1).json().path("messages").get(1).path("content");
        assertThat(replayed).hasSize(5);
        for (int i = 0; i < 3; i++) {
            assertThat(replayed.get(i)).isEqualTo(json(first.blocks().get(i)));
        }
        assertThat(replayed.get(0).path("signature").asString())
                .isEqualTo("EqQBCgIYAhIM1gbcDa9GJwZA2b3hGgxBzlrZe2WAm0P8O5FJFMfLkkpDKwFEnPAgVuj5E4BCbQ==");
        assertThat(replayed.get(3).toString()).isEqualTo("{\"type\":\"text\",\"text\":\"Je cherche le fer.\"}");
        assertThat(replayed.get(4).path("input").toString()).isEqualTo("{\"query\":\"fer\"}");
    }

    @Test
    void cumule_l_usage_d_entree_de_cache_et_de_sortie() {
        server.stream("usage.sse");

        assertThat(appeler().usage()).isEqualTo(new ModelReply.Usage(1200, 3000, 400, 87));
    }

    @Test
    void compte_zero_pour_un_compteur_absent() {
        server.stream("texte.sse");

        // texte.sse n'annonce aucun cache : lecture et écriture valent 0, l'entrée 25 et la sortie 15.
        assertThat(appeler().usage()).isEqualTo(new ModelReply.Usage(25, 0, 0, 15));
    }

    @ParameterizedTest
    @CsvSource({
            "end_turn,END",
            "stop_sequence,END",
            "tool_use,TOOL_USE",
            "max_tokens,MAX_TOKENS",
            "model_context_window_exceeded,MAX_TOKENS",
            "refusal,REFUSAL",
            "pause_turn,END",
            "raison_inconnue,END"
    })
    void traduit_la_raison_d_arret(String stopReason, ModelReply.Stop expected) {
        server.streamText(flux(stopReason));

        assertThat(appeler().stop()).isEqualTo(expected);
    }

    @Test
    void ne_garde_pas_un_bloc_de_texte_vide() {
        server.streamText("""
                event: content_block_start
                data: {"type":"content_block_start","index":0,"content_block":{"type":"text","text":""}}

                event: content_block_stop
                data: {"type":"content_block_stop","index":0}

                event: message_delta
                data: {"type":"message_delta","delta":{"stop_reason":"end_turn"},"usage":{"output_tokens":2}}

                event: message_stop
                data: {"type":"message_stop"}

                """);

        assertThat(appeler().blocks()).isEmpty();
    }

    @Test
    void lit_un_flux_plus_long_que_le_delai_d_inactivite_tant_que_les_lignes_arrivent() {
        // 11 événements espacés de 100 ms : plus d'une seconde de flux pour un silence toléré de 400 ms.
        server.streamSlowly("texte.sse", 100);

        ModelReply reply = model(server, Duration.ofMillis(400)).stream(request(), deltas::add);

        assertThat(reply.stop()).isEqualTo(ModelReply.Stop.END);
        assertThat(deltas).hasSize(4);
    }

    private static JsonNode json(ModelBlock block) {
        return Json.MAPPER.readTree(((ModelBlock.Opaque) block).rawJson());
    }
}
