package com.satisfactorycopilot.domain;

import java.util.Objects;

/**
 * Quantité d'un item consommée ou produite <strong>par cycle</strong> de recette.
 * <p>
 * L'unité est celle du domaine : pièces pour un solide, m³ pour un fluide.
 * La conversion depuis le format du jeu (fluides ×1000) est la responsabilité de l'adaptateur.
 */
public record ItemAmount(ItemId item, double quantity) {

    public ItemAmount {
        Objects.requireNonNull(item, "item");
        if (!Double.isFinite(quantity) || quantity <= 0) {
            throw new IllegalArgumentException("quantity must be finite and > 0, got " + quantity);
        }
    }

    public static ItemAmount of(String itemId, double quantity) {
        return new ItemAmount(ItemId.of(itemId), quantity);
    }
}
