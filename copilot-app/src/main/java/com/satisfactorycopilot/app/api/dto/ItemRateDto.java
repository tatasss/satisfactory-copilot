package com.satisfactorycopilot.app.api.dto;

/** Débit d'un item, en pièces/min ou en m³/min selon {@code item.form}. Nombre brut, sans arrondi (D-19). */
public record ItemRateDto(ItemDto item, double ratePerMinute) {
}
