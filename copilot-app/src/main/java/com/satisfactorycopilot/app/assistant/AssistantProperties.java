package com.satisfactorycopilot.app.assistant;

import com.satisfactorycopilot.application.assistant.AssistantSettings;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.util.List;

/**
 * Réglages de l'assistant de « Mon usine » (D-131 à D-138). Les valeurs par défaut sont dans {@code application.yml} ;
 * celles d'ici ne servent qu'aux contextes qui ne le chargent pas.
 *
 * @param apiKey          clé de l'API Claude ; vide ou blanche, l'assistant est indisponible. Jamais dans un journal,
 *                        un {@link #toString()}, ni une réponse (D-131)
 * @param model           modèle par défaut ; vide ou blanc : {@value #DEFAULT_MODEL}
 * @param effort          effort par défaut ; vide ou blanc : {@value #DEFAULT_EFFORT}
 * @param allowedModels   modèles que la question peut choisir, avec leur nom affiché
 * @param maxToolRounds   tours d'outils au plus par question
 * @param maxOutputTokens tokens de sortie au plus par appel
 * @param maxExchanges    échanges au plus par conversation, la question courante comprise
 * @param maxQuestionLength caractères au plus dans une question
 * @param maxHistoryTextLength caractères au plus dans une question ou une réponse de l'historique
 * @param maxDigestLength caractères au plus dans le condensé de l'usine
 * @param maxConcurrent   questions simultanées au plus ; au-delà, 429
 */
@ConfigurationProperties(AssistantProperties.PREFIX)
public record AssistantProperties(
        @DefaultValue("") String apiKey,
        @DefaultValue("") String model,
        @DefaultValue("") String effort,
        List<AllowedModel> allowedModels,
        @DefaultValue("6") int maxToolRounds,
        @DefaultValue("8000") int maxOutputTokens,
        @DefaultValue("20") int maxExchanges,
        @DefaultValue("2000") int maxQuestionLength,
        @DefaultValue("20000") int maxHistoryTextLength,
        @DefaultValue("200000") int maxDigestLength,
        @DefaultValue("2") int maxConcurrent) {

    public static final String PREFIX = "copilot.assistant";
    public static final String DEFAULT_MODEL = "claude-sonnet-5-5";
    public static final String DEFAULT_EFFORT = "medium";

    /** Un modèle permis : son id pour l'API, son nom pour l'affichage. */
    public record AllowedModel(String id, String name) {
    }

    public AssistantProperties {
        if (maxConcurrent < 1) {
            throw new IllegalArgumentException("Les limites de l'assistant doivent valoir au moins 1.");
        }
        allowedModels = allowedModels == null ? List.of() : List.copyOf(allowedModels);
    }

    /** Vrai si une clé est configurée : sans elle, aucune question n'est acceptée. */
    public boolean available() {
        return apiKey != null && !apiKey.isBlank();
    }

    /**
     * Les réglages du cas d'usage, avec les défauts quand {@code model} ou {@code effort} sont vides.
     *
     * @throws InvalidAssistantSettingsException modèle ou effort par défaut hors de la liste permise, limite nulle
     */
    AssistantSettings settings() {
        try {
            return new AssistantSettings(orDefault(model, DEFAULT_MODEL), orDefault(effort, DEFAULT_EFFORT),
                    allowedModels.stream().map(AllowedModel::id).toList(), AssistantSettings.EFFORTS, maxToolRounds,
                    maxOutputTokens, maxExchanges, maxQuestionLength, maxHistoryTextLength, maxDigestLength);
        } catch (IllegalArgumentException e) {
            throw new InvalidAssistantSettingsException(e.getMessage(), e);
        }
    }

    private static String orDefault(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.strip();
    }

    /** Sans la clé : un enregistrement afficherait tous ses composants. */
    @Override
    public String toString() {
        return "AssistantProperties[apiKey=" + (available() ? "<définie>" : "<absente>") + ", model=" + model
                + ", effort=" + effort + ", allowedModels=" + allowedModels + "]";
    }
}
