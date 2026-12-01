package com.satisfactorycopilot.app.assistant;

import org.springframework.boot.diagnostics.AbstractFailureAnalyzer;
import org.springframework.boot.diagnostics.FailureAnalysis;

/** Affiche en français, au démarrage, pourquoi les réglages de l'assistant sont refusés et comment les corriger. */
public class AssistantFailureAnalyzer extends AbstractFailureAnalyzer<InvalidAssistantSettingsException> {

    @Override
    protected FailureAnalysis analyze(Throwable rootFailure, InvalidAssistantSettingsException cause) {
        return new FailureAnalysis(cause.getMessage(),
                "Corriger les variables ANTHROPIC_MODEL, ANTHROPIC_EFFORT et ANTHROPIC_API_KEY (ou les propriétés "
                        + AssistantProperties.PREFIX + ".*) : le modèle et l'effort par défaut doivent figurer dans "
                        + AssistantProperties.PREFIX + ".allowed-models et parmi low, medium, high, xhigh, max ; laisser"
                        + " ANTHROPIC_MODEL et ANTHROPIC_EFFORT vides pour les valeurs par défaut.", cause);
    }
}
