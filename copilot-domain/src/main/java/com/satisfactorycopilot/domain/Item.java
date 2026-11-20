package com.satisfactorycopilot.domain;

import java.util.Objects;

/**
 * Un item du jeu : ressource brute, pièce, fluide...
 *
 * @param sinkPoints points AWESOME rapportés par unité au Resource Sink (0 si non sinkable)
 */
public record Item(ItemId id, String name, ItemForm form, int sinkPoints) {

    public Item {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(form, "form");
        if (sinkPoints < 0) {
            throw new IllegalArgumentException("sinkPoints must be >= 0, got " + sinkPoints);
        }
    }
}
