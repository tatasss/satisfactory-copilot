package com.satisfactorycopilot.app.assistant;

import com.satisfactorycopilot.app.api.dto.AssistantEvents.ErrorEvent;
import com.satisfactorycopilot.application.assistant.ModelException;
import com.satisfactorycopilot.application.assistant.ModelException.Kind;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Textes français et types des erreurs du fournisseur (D-134, D-138). */
class AssistantErrorsTest {

    private static ErrorEvent of(Kind kind, Integer retryAfter) {
        return AssistantErrors.of(new ModelException(kind, "message anglais secret", retryAfter, null));
    }

    @Test
    void each_provider_error_has_its_type_french_text_and_retry_flag() {
        assertThat(of(Kind.KEY_REFUSED, null)).isEqualTo(new ErrorEvent("/problems/assistant-key-refused",
                "Clé API refusée", "La clé API est refusée. Vérifiez ANTHROPIC_API_KEY.", null, false, null));
        assertThat(of(Kind.CREDIT_EXHAUSTED, null).detail())
                .isEqualTo("Crédit API épuisé. Rechargez votre compte dans la console Anthropic.");
        assertThat(of(Kind.CREDIT_EXHAUSTED, null).type()).isEqualTo("/problems/assistant-credit-exhausted");
        assertThat(of(Kind.SPEND_LIMIT, null).detail()).isEqualTo("Limite de dépense mensuelle atteinte.");
        assertThat(of(Kind.SPEND_LIMIT, null).retryable()).isFalse();
        assertThat(of(Kind.OVERLOADED, null).detail())
                .isEqualTo("Le service est surchargé. Réessayez dans un instant.");
        assertThat(of(Kind.OVERLOADED, null).retryable()).isTrue();
        assertThat(of(Kind.UNREACHABLE, null).detail()).isEqualTo("Le service ne répond pas.");
        assertThat(of(Kind.UNREACHABLE, null).type()).isEqualTo("/problems/assistant-unreachable");
    }

    @Test
    void a_rate_limit_gives_the_delay_when_known() {
        ErrorEvent withDelay = of(Kind.RATE_LIMITED, 12);
        assertThat(withDelay.type()).isEqualTo("/problems/assistant-rate-limited");
        assertThat(withDelay.detail()).isEqualTo("Trop de demandes. Réessayez dans 12 s.");
        assertThat(withDelay.retryAfter()).isEqualTo(12);
        assertThat(withDelay.retryable()).isTrue();

        ErrorEvent without = of(Kind.RATE_LIMITED, null);
        assertThat(without.detail()).isEqualTo("Trop de demandes. Réessayez dans un instant.");
        assertThat(without.retryAfter()).isNull();
    }

    @Test
    void a_refused_request_is_a_generic_internal_error_that_never_leaks_the_provider_message() {
        ErrorEvent event = of(Kind.BAD_REQUEST, null);

        assertThat(event).isEqualTo(AssistantErrors.internal());
        assertThat(event.detail()).isEqualTo("Erreur interne du serveur.");
        assertThat(event.type()).isEqualTo("/problems/internal-error");
        assertThat(event.retryable()).isFalse();
        assertThat(event.toString()).doesNotContain("secret");
    }
}
