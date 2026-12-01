package com.satisfactorycopilot.application.assistant;

import java.util.List;

/**
 * Réglages de l'assistant (D-133) : modèle et effort par défaut, ce qui est permis, et les limites de coût. Un défaut
 * hors de la liste permise est refusé à la construction, pour que le démarrage échoue plutôt que la première question.
 *
 * @param defaultModel      modèle quand la question n'en choisit pas
 * @param defaultEffort     effort quand la question n'en choisit pas
 * @param allowedModels     modèles que la question peut choisir
 * @param allowedEfforts    efforts que la question peut choisir
 * @param maxToolRounds     tours d'outils au plus par question ; au-delà, un dernier appel sans outils
 * @param maxOutputTokens   tokens de sortie au plus par appel
 * @param maxExchanges      échanges au plus dans une conversation, la question courante comprise
 * @param maxQuestionLength caractères au plus dans une question
 * @param maxHistoryTextLength caractères au plus dans une question ou une réponse de l'historique
 * @param maxDigestLength   caractères au plus dans le condensé de l'usine
 */
public record AssistantSettings(String defaultModel, String defaultEffort, List<String> allowedModels,
                                List<String> allowedEfforts, int maxToolRounds, int maxOutputTokens,
                                int maxExchanges, int maxQuestionLength, int maxHistoryTextLength,
                                int maxDigestLength) {

    /** Les cinq niveaux d'effort de l'API. */
    public static final List<String> EFFORTS = List.of("low", "medium", "high", "xhigh", "max");

    public AssistantSettings {
        allowedModels = List.copyOf(allowedModels);
        allowedEfforts = List.copyOf(allowedEfforts);
        if (!allowedModels.contains(defaultModel)) {
            throw new IllegalArgumentException("Le modèle par défaut « " + defaultModel
                    + " » n'est pas dans les modèles permis : " + String.join(", ", allowedModels) + ".");
        }
        if (!allowedEfforts.contains(defaultEffort)) {
            throw new IllegalArgumentException("L'effort par défaut « " + defaultEffort
                    + " » n'est pas dans les efforts permis : " + String.join(", ", allowedEfforts) + ".");
        }
        if (maxToolRounds < 1 || maxOutputTokens < 1 || maxExchanges < 1 || maxQuestionLength < 1
                || maxHistoryTextLength < 1 || maxDigestLength < 1) {
            throw new IllegalArgumentException("Les limites de l'assistant doivent valoir au moins 1.");
        }
    }

    /** Avec les bornes de texte par défaut : 20 000 caractères par texte d'historique, 200 000 pour le condensé. */
    public AssistantSettings(String defaultModel, String defaultEffort, List<String> allowedModels,
                             List<String> allowedEfforts, int maxToolRounds, int maxOutputTokens, int maxExchanges,
                             int maxQuestionLength) {
        this(defaultModel, defaultEffort, allowedModels, allowedEfforts, maxToolRounds, maxOutputTokens, maxExchanges,
                maxQuestionLength, 20_000, 200_000);
    }

    /** Avec les limites de D-133 : 6 tours d'outils, 8 000 tokens de sortie, 20 échanges, 2 000 caractères. */
    public AssistantSettings(String defaultModel, String defaultEffort, List<String> allowedModels,
                             List<String> allowedEfforts) {
        this(defaultModel, defaultEffort, allowedModels, allowedEfforts, 6, 8000, 20, 2000);
    }
}
