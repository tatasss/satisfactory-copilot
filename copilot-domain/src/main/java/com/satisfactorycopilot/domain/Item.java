package com.satisfactorycopilot.domain;

import java.util.Objects;

/**
 * Un item du jeu : ressource brute, pièce, fluide...
 *
 * @param sinkPoints  points AWESOME rapportés par unité au Resource Sink, tels que déclarés par le jeu
 *                    (un fluide peut en avoir sans être sinkable : voir {@code sinkable})
 * @param rawResource ressource extraite de la carte (minerais, eau, pétrole, gaz…), {@code FGResourceDescriptor}.
 *                    Ce n'est pas forcément une source libre du solveur : l'eau a aussi une recette d'extraction
 *                    synthétique (D-09, étape 2 T5)
 * @param sinkable    peut être détruit dans l'AWESOME Sink ; distinct de {@code sinkPoints} (S2-2)
 */
public record Item(ItemId id, String name, ItemForm form, int sinkPoints, boolean rawResource, boolean sinkable) {

    public Item {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(form, "form");
        if (sinkPoints < 0) {
            throw new IllegalArgumentException("sinkPoints must be >= 0, got " + sinkPoints);
        }
        if (sinkable && form.isFluid()) {
            throw new IllegalArgumentException(id + " is a fluid and cannot be sinkable");
        }
    }
}
