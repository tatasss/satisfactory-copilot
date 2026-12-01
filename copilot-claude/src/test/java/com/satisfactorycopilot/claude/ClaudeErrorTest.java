package com.satisfactorycopilot.claude;

import com.satisfactorycopilot.application.assistant.ModelException;
import com.satisfactorycopilot.application.assistant.ModelException.Kind;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static com.satisfactorycopilot.claude.TestRequests.KEY;
import static com.satisfactorycopilot.claude.TestRequests.model;
import static com.satisfactorycopilot.claude.TestRequests.request;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ClaudeErrorTest {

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

    private static String corps(String type, String message) {
        return "{\"type\":\"error\",\"error\":{\"type\":\"" + type + "\",\"message\":\"" + message + "\"}}";
    }

    private ModelException echec() {
        return echec(model(server));
    }

    private ModelException echec(ClaudeLanguageModel model) {
        try {
            model.stream(request(), deltas::add);
        } catch (ModelException e) {
            return e;
        }
        throw new AssertionError("Une ModelException était attendue.");
    }

    @Test
    void refuse_la_cle_sur_un_401() {
        server.error(401, corps("authentication_error", "invalid x-api-key"));

        ModelException e = echec();

        assertThat(e.kind()).isEqualTo(Kind.KEY_REFUSED);
        assertThat(e.retryable()).isFalse();
    }

    @Test
    void tient_un_403_pour_une_cle_refusee() {
        server.error(403, corps("permission_error", "Your API key does not have permission"));

        assertThat(echec().kind()).isEqualTo(Kind.KEY_REFUSED);
    }

    @Test
    void signale_un_credit_epuise_sur_un_402() {
        server.error(402, corps("billing_error", "There is a billing issue with your account."));

        assertThat(echec().kind()).isEqualTo(Kind.CREDIT_EXHAUSTED);
    }

    @Test
    void signale_un_credit_epuise_sur_l_ancien_400_de_solde_insuffisant() {
        server.error(400, corps("invalid_request_error", "Your credit balance is too low to access the API."));

        assertThat(echec().kind()).isEqualTo(Kind.CREDIT_EXHAUSTED);
    }

    @Test
    void rend_le_retry_after_d_un_429_ordinaire() {
        server.error(429, corps("rate_limit_error", "Number of request tokens has exceeded your limit"),
                "retry-after", "17");

        ModelException e = echec();

        assertThat(e.kind()).isEqualTo(Kind.RATE_LIMITED);
        assertThat(e.retryAfterSeconds()).isEqualTo(17);
        assertThat(e.retryable()).isTrue();
    }

    @Test
    void plafonne_le_retry_after_a_une_heure_et_ignore_un_negatif() {
        server.error(429, corps("rate_limit_error", "Trop"), "retry-after", "99999");
        server.error(429, corps("rate_limit_error", "Trop"), "retry-after", "-5");

        assertThat(echec().retryAfterSeconds()).isEqualTo(3600);
        assertThat(echec().retryAfterSeconds()).isNull();
    }

    @Test
    void laisse_le_retry_after_inconnu_quand_l_en_tete_manque_ou_est_une_date() {
        server.error(429, corps("rate_limit_error", "Trop"));
        server.error(429, corps("rate_limit_error", "Trop"), "retry-after", "Wed, 21 Oct 2026 07:28:00 GMT");

        assertThat(echec().retryAfterSeconds()).isNull();
        assertThat(echec().retryAfterSeconds()).isNull();
    }

    @Test
    void distingue_la_limite_de_depense_du_429_ordinaire_et_ne_la_dit_pas_reessayable() {
        server.error(429, """
                {"type":"error","error":{"type":"rate_limit_error","message":"Spend limit reached",
                 "details":{"error_code":"enforced_spend_limit_reached"}}}""", "retry-after", "3600");

        ModelException e = echec();

        assertThat(e.kind()).isEqualTo(Kind.SPEND_LIMIT);
        assertThat(e.retryable()).isFalse();
        assertThat(e.retryAfterSeconds()).isNull();
    }

    @ParameterizedTest
    @CsvSource({
            "529,overloaded_error",
            "500,api_error",
            "503,api_error",
            "504,timeout_error"
    })
    void tient_529_et_les_5xx_pour_une_surcharge_reessayable(int status, String type) {
        server.error(status, corps(type, "Overloaded"));

        ModelException e = echec();

        assertThat(e.kind()).isEqualTo(Kind.OVERLOADED);
        assertThat(e.retryable()).isTrue();
    }

    @Test
    void tient_pour_une_surcharge_un_5xx_dont_le_corps_n_est_pas_du_json() {
        server.error(502, "<html>Bad gateway</html>");

        assertThat(echec().kind()).isEqualTo(Kind.OVERLOADED);
    }

    @Test
    void tient_pour_une_surcharge_un_5xx_sans_corps() {
        server.error(500, "");

        assertThat(echec().kind()).isEqualTo(Kind.OVERLOADED);
    }

    @ParameterizedTest
    @CsvSource({
            "400,invalid_request_error",
            "404,not_found_error",
            "413,request_too_large"
    })
    void tient_un_400_et_les_autres_4xx_pour_une_requete_refusee(int status, String type) {
        server.error(status, corps(type, "max_tokens: Input should be a valid integer"));

        ModelException e = echec();

        assertThat(e.kind()).isEqualTo(Kind.BAD_REQUEST);
        assertThat(e.retryable()).isFalse();
        // Le détail de l'API est dans le message, pour les journaux.
        assertThat(e.getMessage()).contains("max_tokens: Input should be a valid integer");
    }

    @Test
    void classe_un_evenement_error_en_cours_de_flux_et_garde_le_texte_deja_recu() {
        server.stream("erreur-en-cours.sse");

        ModelException e = echec();

        assertThat(e.kind()).isEqualTo(Kind.OVERLOADED);
        assertThat(deltas).containsExactly("Début de la réponse");
    }

    @Test
    void classe_un_evenement_error_de_limite_de_debit_en_cours_de_flux() {
        server.streamText("""
                event: error
                data: {"type":"error","error":{"type":"rate_limit_error","message":"Trop"}}

                """);

        assertThat(echec().kind()).isEqualTo(Kind.RATE_LIMITED);
    }

    @Test
    void tient_pour_une_surcharge_un_evenement_error_de_type_inconnu() {
        server.streamText("event: error\ndata: {\"type\":\"error\",\"error\":{\"type\":\"nouveau\"}}\n\n");

        assertThat(echec().kind()).isEqualTo(Kind.OVERLOADED);
    }

    @Test
    void echoue_en_injoignable_quand_le_flux_s_arrete_avant_message_stop() {
        server.streamText(FakeAnthropic.resource("texte.sse").replace("event: message_stop\n"
                + "data: {\"type\":\"message_stop\"}\n\n", ""));

        assertThat(echec().kind()).isEqualTo(Kind.UNREACHABLE);
    }

    @Test
    void echoue_en_injoignable_sur_un_evenement_illisible() {
        server.streamText("event: message_start\ndata: {pas du json\n\n");

        assertThat(echec().kind()).isEqualTo(Kind.UNREACHABLE);
    }

    @Test
    void echoue_en_injoignable_quand_le_flux_se_tait_plus_longtemps_que_le_delai_d_inactivite() {
        server.streamThenSilence("""
                event: content_block_start
                data: {"type":"content_block_start","index":0,"content_block":{"type":"text","text":""}}

                """);
        long debut = System.nanoTime();

        ModelException e = echec(model(server, Duration.ofMillis(300)));

        assertThat(e.kind()).isEqualTo(Kind.UNREACHABLE);
        assertThat(e.retryable()).isTrue();
        assertThat(Duration.ofNanos(System.nanoTime() - debut)).isLessThan(Duration.ofSeconds(5));
    }

    @Test
    void echoue_en_injoignable_quand_les_en_tetes_tardent_plus_que_le_delai_d_inactivite() {
        server.silenceBeforeHeaders();

        assertThat(echec(model(server, Duration.ofMillis(300))).kind()).isEqualTo(Kind.UNREACHABLE);
    }

    @Test
    void echoue_en_injoignable_quand_la_connexion_est_refusee() {
        server.close();

        assertThat(echec(model(server)).kind()).isEqualTo(Kind.UNREACHABLE);
    }

    @Test
    void s_arrete_et_propage_l_interruption_du_fil() throws Exception {
        server.streamThenSilence("""
                event: content_block_start
                data: {"type":"content_block_start","index":0,"content_block":{"type":"text","text":""}}

                event: content_block_delta
                data: {"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"debut"}}

                """);
        CountDownLatch premierTexte = new CountDownLatch(1);
        AtomicReference<Throwable> echec = new AtomicReference<>();
        AtomicBoolean interrompu = new AtomicBoolean();
        Thread appelant = new Thread(() -> {
            try {
                model(server).stream(request(), delta -> premierTexte.countDown());
            } catch (Throwable t) {
                echec.set(t);
                interrompu.set(Thread.currentThread().isInterrupted());
            }
        });
        appelant.start();
        assertThat(premierTexte.await(5, TimeUnit.SECONDS)).isTrue();
        long debut = System.nanoTime();

        appelant.interrupt();
        appelant.join(5_000);

        assertThat(appelant.isAlive()).isFalse();
        assertThat(echec.get()).isInstanceOf(ModelException.class);
        assertThat(interrompu.get()).as("le drapeau d'interruption est rendu à l'appelant").isTrue();
        assertThat(Duration.ofNanos(System.nanoTime() - debut)).isLessThan(Duration.ofSeconds(3));
    }

    @Test
    void laisse_remonter_l_exception_de_l_ecouteur_et_arrete_la_lecture() {
        server.stream("texte.sse");

        assertThatThrownBy(() -> model(server).stream(request(), delta -> {
            throw new IllegalStateException("client parti");
        })).isInstanceOf(IllegalStateException.class).hasMessage("client parti");
    }

    @Test
    void ne_met_jamais_la_cle_dans_un_message_d_erreur() {
        server.error(401, corps("authentication_error", "invalid x-api-key"));
        server.error(400, corps("invalid_request_error", "mauvais corps"));

        assertThat(echec().getMessage()).doesNotContain(KEY);
        assertThat(echec().getMessage()).doesNotContain(KEY);
    }
}
