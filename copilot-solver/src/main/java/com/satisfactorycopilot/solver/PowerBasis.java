package com.satisfactorycopilot.solver;

/**
 * Ce que mesure le critère {@link Criterion#POWER} (D-10, W-01) : la puissance minimale, moyenne ou maximale de
 * chaque recette ({@link com.satisfactorycopilot.domain.PowerRange}), à 100 % d'horloge. Ne diffère que pour les
 * machines à puissance variable.
 */
public enum PowerBasis {
    MIN,
    /** Défaut : la moyenne en jeu. */
    AVERAGE,
    MAX
}
