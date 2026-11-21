package com.satisfactorycopilot.solver;

import com.satisfactorycopilot.domain.PowerRange;
import com.satisfactorycopilot.domain.Recipe;

import java.util.Objects;

/**
 * Usage d'une recette dans un plan (D-11) : nombre de machines exact (à 100 %), et proposition jouable
 * « ⌈n⌉ machines à x % », avec sa puissance cadencée (W-02).
 */
public record RecipeUsage(Recipe recipe, double machines, long roundedMachines, double clockPercent,
                          PowerRange clockedPower) {

    /**
     * Exposant de la loi de puissance de l'horloge des bâtiments de production et des extracteurs : P × (x / 100)^1,321928
     * (wiki, « Tutorial:Advanced clock speed » et « Clock speed », relevé du 2026-11-21 : log2(2,5) arrondi ; 1,6 avant la
     * 0.7). Appliqué aussi aux deux bornes des machines à puissance variable : hypothèse non sourcée (T4).
     */
    public static final double CLOCK_EXPONENT = 1.321928;

    /** Horloge la plus basse du jeu, en %. */
    public static final double MIN_CLOCK = 1;

    /** Précision de l'horloge du jeu : 4 décimales, soit 10 000 pas par %. */
    public static final double CLOCK_STEPS_PER_PERCENT = 1e4;

    public RecipeUsage {
        Objects.requireNonNull(recipe, "recipe");
        Objects.requireNonNull(clockedPower, "clockedPower");
    }

    /**
     * Arrondi tolérant au bruit du solveur : 8,000000000000139 machines donnent 8 machines à 100 %, pas 9. L'horloge est
     * plafonnée à 100 %, arrondie au-dessus à 4 décimales (saisissable en jeu, le débit n'est jamais manqué) et
     * au moins {@link #MIN_CLOCK} (une recette infime tourne alors avec un léger excédent).
     */
    static RecipeUsage of(Recipe recipe, double machines) {
        if (!(machines > 0) || !Double.isFinite(machines)) {
            throw new IllegalArgumentException("machines must be positive and finite, got " + machines);
        }
        // Bruit juste au-dessus d'un entier k ≥ 1 (au plus 1e-9 relatif) : k machines. Pas n × (1 − 1e-9) arrondi, qui
        // retirait des machines aux très grands n (3e9 → 2 999 999 997, revue finale).
        double below = Math.floor(machines);
        long rounded = below >= 1 && machines - below <= 1e-9 * machines ? (long) below : (long) Math.ceil(machines);
        double exact = Math.min(100, machines / rounded * 100);
        // Le petit retrait absorbe le bruit d'arrondi de la division (75 % ne devient pas 75,0001 %) ; diviser un nombre
        // entier de pas donne le double le plus proche de la valeur décimale (83,3334 et non 83,33340000000001).
        double steps = Math.ceil(exact * CLOCK_STEPS_PER_PERCENT - 1e-6);
        double clock = Math.max(MIN_CLOCK, steps / CLOCK_STEPS_PER_PERCENT);
        return new RecipeUsage(recipe, machines, rounded, clock, clockedPower(recipe, rounded, clock));
    }

    /** Puissance de {@code rounded} machines à {@code clockPercent} : chaque borne × (x / 100)^{@link #CLOCK_EXPONENT}. */
    static PowerRange clockedPower(Recipe recipe, long rounded, double clockPercent) {
        double factor = rounded * Math.pow(clockPercent / 100, CLOCK_EXPONENT);
        return new PowerRange(recipe.power().minMW() * factor, recipe.power().maxMW() * factor);
    }
}
