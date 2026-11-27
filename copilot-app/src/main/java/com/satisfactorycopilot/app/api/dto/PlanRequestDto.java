package com.satisfactorycopilot.app.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * Corps de {@code POST /api/plans} (D-17). Mode, critères, plafonds et politiques de surplus gardent les défauts du
 * solveur en v1.
 *
 * @param targets            objectifs, non vide, sans item en double
 * @param alternateRecipeIds recettes alternatives choisies une à une ; absent = aucune
 * @param tier               palier de progression dans [0, 9] ; absent = 9
 */
@Schema(description = "Une propriété inconnue est rejetée (400)")
public record PlanRequestDto(
        @Schema(description = "Objectifs, non vide, sans item en double", requiredMode = Schema.RequiredMode.REQUIRED)
        List<TargetDto> targets,
        @Schema(description = "Recettes alternatives choisies ; absent = aucune")
        List<String> alternateRecipeIds,
        @Schema(description = "Palier de progression, de 0 à 9 ; absent = 9", minimum = "0", maximum = "9")
        Integer tier) {

    /** Palier par défaut : toute la progression du jeu (D-17). */
    public static final int DEFAULT_TIER = 9;
}
