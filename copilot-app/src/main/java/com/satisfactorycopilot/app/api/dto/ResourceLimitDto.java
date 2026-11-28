package com.satisfactorycopilot.app.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Plafond saisi : débit maximal d'extraction d'une source libre (D-08b, D-71).
 *
 * @param itemId        source libre, voir {@code GET /api/resources}
 * @param ratePerMinute débit maximal, 0 si le joueur n'a pas cette ressource
 */
public record ResourceLimitDto(
        @Schema(example = "Desc_OreIron_C", requiredMode = Schema.RequiredMode.REQUIRED) String itemId,
        @Schema(description = "Débit maximal dans [0, 1e6] ; 0 = le joueur n'a pas cette ressource", example = "480",
                minimum = "0", maximum = "1000000", requiredMode = Schema.RequiredMode.REQUIRED)
        Double ratePerMinute) {
}
