package com.satisfactorycopilot.app.assistant;

/** Les réglages de l'assistant sont incohérents au démarrage ; expliqué en français par {@link AssistantFailureAnalyzer}. */
public class InvalidAssistantSettingsException extends RuntimeException {

    public InvalidAssistantSettingsException(String message, Throwable cause) {
        super(message, cause);
    }
}
