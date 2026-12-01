package com.satisfactorycopilot.app.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * Réponse de {@code GET /api/assistant} (D-134, D-138) : de quoi construire le panneau de l'assistant. Jamais la clé.
 *
 * @param available         vrai si une clé API est configurée
 * @param defaultModel      modèle utilisé quand la question n'en choisit pas
 * @param defaultEffort     effort utilisé quand la question n'en choisit pas
 * @param models            modèles que la question peut choisir
 * @param efforts           niveaux d'effort permis, du plus bas au plus haut
 * @param maxExchanges      échanges au plus dans une conversation, la question courante comprise
 * @param maxQuestionLength caractères au plus dans une question
 */
@Schema(description = "État de l'assistant : disponibilité (clé API configurée), modèles et efforts permis, limites")
public record AssistantStatusDto(
        @Schema(description = "Vrai si une clé API est configurée ; sinon POST /api/assistant/messages répond 503")
        boolean available,
        @Schema(description = "Modèle utilisé quand la question n'en choisit pas", example = "claude-sonnet-5-5")
        String defaultModel,
        @Schema(description = "Effort utilisé quand la question n'en choisit pas", example = "medium")
        String defaultEffort,
        @Schema(description = "Modèles que la question peut choisir") List<AssistantModelDto> models,
        @Schema(description = "Niveaux d'effort permis, du plus bas au plus haut",
                example = "[\"low\", \"medium\", \"high\", \"xhigh\", \"max\"]")
        List<String> efforts,
        @Schema(description = "Échanges au plus dans une conversation, la question courante comprise")
        int maxExchanges,
        @Schema(description = "Caractères au plus dans une question") int maxQuestionLength) {

    /**
     * Un modèle permis.
     *
     * @param id   id pour l'API
     * @param name nom affiché
     */
    @Schema(name = "AssistantModelDto", description = "Un modèle que la question peut choisir")
    public record AssistantModelDto(
            @Schema(example = "claude-sonnet-5-5") String id,
            @Schema(example = "Sonnet 5.5") String name) {
    }
}
