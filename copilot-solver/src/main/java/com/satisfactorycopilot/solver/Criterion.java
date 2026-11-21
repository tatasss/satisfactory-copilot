package com.satisfactorycopilot.solver;

/**
 * Critère d'optimisation (D-02), chacun dans son unité. L'extraction des sources libres ne compte ni en MW ni en
 * machines : c'est la limite assumée de D-09.
 */
public enum Criterion implements Level {
    /** Ressources pondérées par rareté (S3-2), en millionièmes de la carte : Σ extraction / maximum × 10⁶. */
    WEIGHTED_RESOURCES,
    /** Puissance moyenne en MW, Σ machines × {@code PowerRange.average()} (le choix min/moy/max arrive en T4). */
    POWER,
    /** Nombre de machines à 100 %, Σ machines. */
    MACHINES
}
