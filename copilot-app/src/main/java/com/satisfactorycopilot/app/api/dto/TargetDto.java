package com.satisfactorycopilot.app.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Objectif de production demandé (D-17).
 *
 * @param itemId        identifiant du jeu, par exemple {@code Desc_Computer_C}
 * @param ratePerMinute débit voulu, en pièces/min ou en m³/min selon la forme de l'item
 */
public record TargetDto(
        @Schema(example = "Desc_Computer_C", requiredMode = Schema.RequiredMode.REQUIRED) String itemId,
        @Schema(description = "Débit voulu, dans [1e-6, 1e9] : pièces/min (SOLID) ou m³/min (LIQUID, GAS)", example = "5",
                requiredMode = Schema.RequiredMode.REQUIRED)
        Double ratePerMinute) {
}
