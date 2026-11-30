package com.satisfactorycopilot.application.factory;

/**
 * Contenu d'un emplacement d'inventaire de machine (D-123).
 *
 * @param itemId id de l'item (classe du jeu, {@code Desc_IronPlate_C})
 * @param count  nombre d'items dans l'emplacement
 */
public record Stack(String itemId, double count) {
}
