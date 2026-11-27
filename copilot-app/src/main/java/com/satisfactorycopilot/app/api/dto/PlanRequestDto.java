package com.satisfactorycopilot.app.api.dto;

import java.util.List;

/**
 * Corps de {@code POST /api/plans} (D-17). Mode, critères, plafonds et politiques de surplus gardent les défauts du
 * solveur en v1.
 *
 * @param targets            objectifs, non vide, sans item en double
 * @param alternateRecipeIds recettes alternatives choisies une à une ; absent = aucune
 * @param tier               palier de progression dans [0, 9] ; absent = 9
 */
public record PlanRequestDto(List<TargetDto> targets, List<String> alternateRecipeIds, Integer tier) {

    /** Palier par défaut : toute la progression du jeu (D-17). */
    public static final int DEFAULT_TIER = 9;
}
