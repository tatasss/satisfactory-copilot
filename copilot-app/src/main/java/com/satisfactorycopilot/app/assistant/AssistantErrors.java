package com.satisfactorycopilot.app.assistant;

import com.satisfactorycopilot.app.api.dto.AssistantEvents.ErrorEvent;
import com.satisfactorycopilot.application.assistant.ModelException;

/** Traduit une erreur du fournisseur du modèle en événement {@code error} : textes français de D-134 et D-138. */
final class AssistantErrors {

    static final String INTERNAL_TYPE = "/problems/internal-error";

    private AssistantErrors() {
    }

    /** L'événement d'une erreur du fournisseur ; le message de l'exception ne part jamais au client. */
    static ErrorEvent of(ModelException e) {
        Integer retryAfter = e.kind() == ModelException.Kind.RATE_LIMITED ? e.retryAfterSeconds() : null;
        return switch (e.kind()) {
            case KEY_REFUSED -> event("assistant-key-refused", "Clé API refusée",
                    "La clé API est refusée. Vérifiez ANTHROPIC_API_KEY.", null, e);
            case CREDIT_EXHAUSTED -> event("assistant-credit-exhausted", "Crédit API épuisé",
                    "Crédit API épuisé. Rechargez votre compte dans la console Anthropic.", null, e);
            case SPEND_LIMIT -> event("assistant-spend-limit", "Limite de dépense atteinte",
                    "Limite de dépense mensuelle atteinte.", null, e);
            case RATE_LIMITED -> event("assistant-rate-limited", "Trop de demandes",
                    retryAfter == null ? "Trop de demandes. Réessayez dans un instant."
                            : "Trop de demandes. Réessayez dans " + retryAfter + " s.", retryAfter, e);
            case OVERLOADED -> event("assistant-overloaded", "Service surchargé",
                    "Le service est surchargé. Réessayez dans un instant.", null, e);
            case UNREACHABLE -> unreachable();
            // Une requête refusée par l'API est une anomalie de notre côté : rien d'utile à dire à l'utilisateur.
            case BAD_REQUEST -> internal();
        };
    }

    /** Le fournisseur injoignable ou muet, ou l'émetteur arrivé à son délai : on peut réessayer. */
    static ErrorEvent unreachable() {
        return new ErrorEvent("/problems/assistant-unreachable", "Service injoignable", "Le service ne répond pas.",
                null, true, null);
    }

    /** Toute autre anomalie : générique, la pile est dans le journal. */
    static ErrorEvent internal() {
        return new ErrorEvent(INTERNAL_TYPE, "Erreur interne", "Erreur interne du serveur.", null, false, null);
    }

    private static ErrorEvent event(String code, String title, String detail, Integer retryAfter, ModelException e) {
        return new ErrorEvent("/problems/" + code, title, detail, retryAfter, e.retryable(), null);
    }
}
