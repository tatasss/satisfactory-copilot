package com.satisfactorycopilot.app.api.dto;

/**
 * Objectif de production demandé (D-17).
 *
 * @param itemId        identifiant du jeu, par exemple {@code Desc_Computer_C}
 * @param ratePerMinute débit voulu, en pièces/min ou en m³/min selon la forme de l'item
 */
public record TargetDto(String itemId, Double ratePerMinute) {
}
