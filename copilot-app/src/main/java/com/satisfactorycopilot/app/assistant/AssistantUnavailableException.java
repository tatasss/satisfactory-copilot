package com.satisfactorycopilot.app.assistant;

/** Aucune clé API n'est configurée : l'assistant ne répond pas ; traduit en 503 par {@code ApiExceptionHandler}. */
public class AssistantUnavailableException extends RuntimeException {

    public AssistantUnavailableException() {
        super("assistant indisponible : aucune clé API");
    }
}
