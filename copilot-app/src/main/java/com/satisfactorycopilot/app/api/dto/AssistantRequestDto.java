package com.satisfactorycopilot.app.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * Corps de {@code POST /api/assistant/messages} (D-133, D-138). Le back est sans état : le client renvoie le rapport
 * d'usine et l'historique à chaque question.
 *
 * @param report   rapport d'usine, tel que {@code POST /api/factory-reports} l'a rendu
 * @param history  échanges passés, en texte seul
 * @param question la question
 * @param model    modèle choisi, un des modèles de {@code GET /api/assistant}
 * @param effort   effort choisi, un des efforts de {@code GET /api/assistant}
 */
@Schema(description = "Une question sur l'usine, avec le rapport d'usine et l'historique de la conversation. Une"
        + " propriété inconnue est rejetée (400). Corps limité à 16 Mo")
public record AssistantRequestDto(
        @Schema(description = "Rapport d'usine tel que POST /api/factory-reports l'a rendu ; les recettes"
                + " alternatives de progress.alternateRecipeIds inconnues du catalogue sont ignorées",
                requiredMode = Schema.RequiredMode.REQUIRED)
        FactoryReportDto report,
        @Schema(description = "Échanges passés, en texte seul ; au plus maxExchanges - 1 (GET /api/assistant)")
        List<AssistantExchangeDto> history,
        @Schema(description = "La question, au plus maxQuestionLength caractères (GET /api/assistant)",
                requiredMode = Schema.RequiredMode.REQUIRED)
        String question,
        @Schema(description = "Modèle choisi ; absent : le modèle par défaut", example = "claude-sonnet-5-5")
        String model,
        @Schema(description = "Effort choisi ; absent : l'effort par défaut", example = "medium")
        String effort) {

    /**
     * Un échange passé.
     *
     * @param question la question posée
     * @param answer   le texte final de la réponse
     */
    @Schema(name = "AssistantExchangeDto", description = "Un échange passé : la question et le texte de la réponse")
    public record AssistantExchangeDto(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String question,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String answer) {
    }
}
