package com.satisfactorycopilot.application.assistant;

/**
 * Erreur du fournisseur du modèle, déjà classée (D-134, D-138). Le message est en français, pour les logs ; le texte
 * montré à l'utilisateur dépend du genre.
 */
public class ModelException extends RuntimeException {

    public enum Kind {
        /** Clé refusée (401). */
        KEY_REFUSED,
        /** Crédit épuisé (402). */
        CREDIT_EXHAUSTED,
        /** Limite de dépense mensuelle atteinte (429 particulier) : ne pas réessayer. */
        SPEND_LIMIT,
        /** Trop de demandes (429) : réessayable après {@link #retryAfterSeconds()}. */
        RATE_LIMITED,
        /** Service surchargé (529) ou en erreur (5xx) : réessayable. */
        OVERLOADED,
        /** Réseau ou délai dépassé : réessayable. */
        UNREACHABLE,
        /** Requête refusée (400) : une anomalie de notre côté. */
        BAD_REQUEST
    }

    private final Kind kind;
    private final Integer retryAfterSeconds;

    public ModelException(Kind kind, String message, Integer retryAfterSeconds, Throwable cause) {
        super(message, cause);
        this.kind = kind;
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public ModelException(Kind kind, String message) {
        this(kind, message, null, null);
    }

    public Kind kind() {
        return kind;
    }

    /** Délai conseillé avant de réessayer, en secondes ; {@code null} s'il n'est pas connu. */
    public Integer retryAfterSeconds() {
        return retryAfterSeconds;
    }

    /** Vrai si l'utilisateur peut réessayer la même question. */
    public boolean retryable() {
        return kind == Kind.RATE_LIMITED || kind == Kind.OVERLOADED || kind == Kind.UNREACHABLE;
    }
}
