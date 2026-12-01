package com.satisfactorycopilot.claude;

import com.satisfactorycopilot.application.assistant.ModelException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

import static com.satisfactorycopilot.claude.TestRequests.KEY;
import static com.satisfactorycopilot.claude.TestRequests.model;
import static com.satisfactorycopilot.claude.TestRequests.request;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Ce que le client journalise (slf4j-simple, sur stderr, jusqu'au niveau debug : {@code simplelogger.properties} de
 * test) : le type d'erreur, le statut et le {@code request-id}, jamais la clé (D-131).
 */
class ClaudeLogTest {

    private FakeAnthropic server;
    private PrintStream stderrInitial;
    private final ByteArrayOutputStream journal = new ByteArrayOutputStream();

    @BeforeEach
    void capturer() {
        server = new FakeAnthropic();
        stderrInitial = System.err;
        System.setErr(new PrintStream(journal, true, StandardCharsets.UTF_8));
    }

    @AfterEach
    void restaurer() {
        System.setErr(stderrInitial);
        server.close();
    }

    private String journal() {
        return journal.toString(StandardCharsets.UTF_8);
    }

    @Test
    void journalise_le_statut_le_type_et_le_request_id_d_un_refus_sans_la_cle() {
        server.error(401, "{\"type\":\"error\",\"error\":{\"type\":\"authentication_error\",\"message\":\"invalid x-api-key\"}}");

        assertThatThrownBy(() -> model(server).stream(request(), delta -> {
        })).isInstanceOf(ModelException.class);

        assertThat(journal()).contains("401", "authentication_error", "req_err", "KEY_REFUSED")
                .doesNotContain(KEY).doesNotContain("sk-ant");
    }

    @Test
    void journalise_le_detail_d_un_400_pour_comprendre_l_anomalie() {
        server.error(400, "{\"type\":\"error\",\"error\":{\"type\":\"invalid_request_error\",\"message\":\"max_tokens: trop grand\"}}");

        assertThatThrownBy(() -> model(server).stream(request(), delta -> {
        })).isInstanceOf(ModelException.class);

        assertThat(journal()).contains("400", "invalid_request_error", "max_tokens: trop grand")
                .doesNotContain(KEY);
    }

    @Test
    void journalise_une_erreur_en_cours_de_flux_avec_le_request_id_de_la_reponse() {
        server.stream("erreur-en-cours.sse");

        assertThatThrownBy(() -> model(server).stream(request(), delta -> {
        })).isInstanceOf(ModelException.class);

        assertThat(journal()).contains("overloaded_error", "req_ok").doesNotContain(KEY);
    }

    @Test
    void ne_journalise_ni_la_cle_ni_les_en_tetes_d_une_requete_reussie_ou_coupee() {
        server.stream("outil.sse").streamThenSilence("event: message_start\ndata: {\"type\":\"message_start\"}\n\n");

        model(server).stream(request(), delta -> {
        });
        assertThatThrownBy(() -> model(server, Duration.ofMillis(300)).stream(request(), delta -> {
        })).isInstanceOf(ModelException.class);

        assertThat(journal()).contains("req_ok").doesNotContain(KEY).doesNotContain("x-api-key")
                .doesNotContainIgnoringCase("anthropic-version");
    }

    @Test
    void ne_journalise_pas_la_cle_quand_la_connexion_est_refusee() {
        server.close();

        assertThatThrownBy(() -> model(server).stream(request(), delta -> {
        })).isInstanceOf(ModelException.class).satisfies(e -> assertThat(e.toString()).doesNotContain(KEY));

        assertThat(journal()).doesNotContain(KEY);
    }
}
