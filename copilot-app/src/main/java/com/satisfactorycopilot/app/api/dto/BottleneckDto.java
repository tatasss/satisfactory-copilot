package com.satisfactorycopilot.app.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Contrainte qui borne λ, dans un plan (200) comme dans un plan impossible (422) (D-72).
 *
 * @param kind {@code CAP} : plafond d'extraction saturé ; {@code FORBIDDEN_SURPLUS} : item qui ne peut pas rester en
 *             surplus
 */
public record BottleneckDto(
        @Schema(description = "Valeurs de Bottleneck.Kind du solveur ; OpenApiContractTest vérifie la liste",
                allowableValues = {"CAP", "FORBIDDEN_SURPLUS"})
        String kind,
        ItemDto item) {
}
