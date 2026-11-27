package com.satisfactorycopilot.app.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Débit d'un item, en pièces/min ou en m³/min selon {@code item.form}. Nombre brut, sans arrondi (D-19). */
public record ItemRateDto(ItemDto item,
                          @Schema(description = "Débit brut : pièces/min pour un item SOLID, m³/min pour LIQUID ou GAS")
                          double ratePerMinute) {
}
