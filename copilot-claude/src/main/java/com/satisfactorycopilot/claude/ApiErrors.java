package com.satisfactorycopilot.claude;

import com.satisfactorycopilot.application.assistant.ModelException;
import com.satisfactorycopilot.application.assistant.ModelException.Kind;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;

/**
 * Traduit les erreurs de l'API en {@link ModelException} (D-134, D-138) : la réponse HTTP d'un appel refusé, ou un
 * événement {@code error} au milieu d'un flux. Le corps d'une erreur est {@code {"type":"error","error":{"type",
 * "message","details"?}}}.
 *
 * <p>Chaque erreur est journalisée avec son genre, son statut, le type de l'API et le {@code request-id}, jamais avec
 * la clé ni les en-têtes de la requête. Le message de l'API n'est journalisé que pour une requête refusée (400) : c'est
 * là qu'il explique l'anomalie.
 */
final class ApiErrors {

    private static final Logger LOG = LoggerFactory.getLogger(ApiErrors.class);

    private static final int MAX_LOGGED_MESSAGE = 500;

    /** Plafond de {@code retry-after} : un en-tête délirant ne doit pas bloquer le client pour des heures. */
    private static final int MAX_RETRY_AFTER_SECONDS = 3600;

    private ApiErrors() {
    }

    /** L'erreur d'une réponse HTTP qui n'est pas un succès. */
    static ModelException ofResponse(int status, String body, String retryAfter, String requestId) {
        JsonNode error = parse(body).path("error");
        return classify(status, error.path("type").asString(""), error.path("message").asString(""),
                error.path("details").path("error_code").asString(""), parseRetryAfter(retryAfter), requestId);
    }

    /** L'erreur d'un événement {@code error} reçu après le début du flux (le statut HTTP était 200). */
    static ModelException ofStreamEvent(JsonNode event, String requestId) {
        JsonNode error = event.path("error");
        return classify(0, error.path("type").asString(""), error.path("message").asString(""),
                error.path("details").path("error_code").asString(""), null, requestId);
    }

    private static ModelException classify(int status, String type, String message, String code, Integer retryAfter,
                                           String requestId) {
        Kind kind;
        String text;
        // Avant le 402 actuel, l'API signalait un solde épuisé par un 400 « credit balance is too low ».
        if (status == 402 || type.equals("billing_error")
                || (status == 400 && message.toLowerCase(java.util.Locale.ROOT).contains("credit balance"))) {
            kind = Kind.CREDIT_EXHAUSTED;
            text = "Crédit de l'API épuisé";
        } else if (status == 401 || status == 403 || type.equals("authentication_error")
                || type.equals("permission_error")) {
            kind = Kind.KEY_REFUSED;
            text = "Clé de l'API refusée";
        } else if (status == 429 || type.equals("rate_limit_error")) {
            if (code.equals("enforced_spend_limit_reached")) {
                kind = Kind.SPEND_LIMIT;
                text = "Limite de dépense mensuelle de l'API atteinte";
            } else {
                kind = Kind.RATE_LIMITED;
                text = "Trop de demandes à l'API";
            }
        } else if (status >= 500 || type.equals("overloaded_error") || type.equals("api_error")
                || type.equals("timeout_error")) {
            kind = Kind.OVERLOADED;
            text = "API surchargée ou en erreur";
        } else if (status >= 400) {
            kind = Kind.BAD_REQUEST;
            text = "Requête refusée par l'API";
        } else {
            // Événement d'erreur d'un type que nous ne connaissons pas, au milieu d'un flux : le fournisseur a
            // accepté la requête, donc on le tient pour passager.
            kind = Kind.OVERLOADED;
            text = "Erreur de l'API en cours de flux";
        }
        String detail = kind == Kind.BAD_REQUEST ? truncate(message) : "";
        LOG.warn("Erreur de l'API Claude : genre={}, statut={}, type={}, request-id={}{}", kind,
                status == 0 ? "flux" : status, type.isEmpty() ? "?" : type, requestId,
                detail.isEmpty() ? "" : ", message=" + detail);
        String full = text + " (" + (status == 0 ? "en cours de flux" : "statut " + status)
                + (type.isEmpty() ? "" : ", " + type) + ", request-id " + requestId + ")"
                + (detail.isEmpty() ? "." : " : " + detail);
        return new ModelException(kind, full, kind == Kind.RATE_LIMITED ? retryAfter : null, null);
    }

    /** {@code retry-after} en secondes entières ; une valeur absente, une date ou un nombre illisible donnent {@code null}. */
    static Integer parseRetryAfter(String header) {
        if (header == null || header.isBlank()) {
            return null;
        }
        try {
            double seconds = Double.parseDouble(header.strip());
            return seconds >= 0 ? (int) Math.min(Math.ceil(seconds), MAX_RETRY_AFTER_SECONDS) : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static JsonNode parse(String body) {
        try {
            return Json.MAPPER.readTree(body == null ? "" : body);
        } catch (JacksonException e) {
            // Un corps qui n'est pas du JSON (page d'un proxy) : seul le statut compte.
            return Json.MAPPER.createObjectNode();
        }
    }

    private static String truncate(String message) {
        return message.length() <= MAX_LOGGED_MESSAGE ? message : message.substring(0, MAX_LOGGED_MESSAGE) + "…";
    }
}
