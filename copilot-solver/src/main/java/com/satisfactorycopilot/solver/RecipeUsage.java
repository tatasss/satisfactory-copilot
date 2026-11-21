package com.satisfactorycopilot.solver;

import com.satisfactorycopilot.domain.Recipe;

/**
 * Usage d'une recette dans un plan (D-11) : nombre de machines exact (à 100 %), et proposition jouable
 * « ⌈n⌉ machines à x % ».
 */
public record RecipeUsage(Recipe recipe, double machines, int roundedMachines, double clockPercent) {

    /**
     * Arrondi tolérant au bruit du solveur : 8,000000000000139 machines donnent 8 machines à 100 %, pas 9 ; l'horloge
     * est plafonnée à 100 %.
     */
    static RecipeUsage of(Recipe recipe, double machines) {
        if (!(machines > 0) || !Double.isFinite(machines)) {
            throw new IllegalArgumentException("machines must be positive and finite, got " + machines);
        }
        int rounded = Math.max(1, (int) Math.ceil(machines * (1 - 1e-9)));
        return new RecipeUsage(recipe, machines, rounded, Math.min(100, machines / rounded * 100));
    }
}
