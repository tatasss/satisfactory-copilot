package com.satisfactorycopilot.domain;

/**
 * Consommation électrique d'<strong>une machine</strong> exécutant la recette à 100 % d'horloge, en MW (D-10) ;
 * le solveur la multiplie par le nombre de machines.
 * <p>
 * Pour une machine fixe, {@code min == max}. Pour une machine à puissance variable (Converter, Particle
 * Accelerator, Quantum Encoder), la consommation oscille entre {@code min} et {@code max} au cours du cycle ;
 * le solveur choisit d'optimiser sur le minimum, la moyenne ou le maximum.
 */
public record PowerRange(double minMW, double maxMW) {

    public PowerRange {
        if (!Double.isFinite(minMW) || !Double.isFinite(maxMW) || minMW < 0 || minMW > maxMW) {
            throw new IllegalArgumentException("power range must be finite with 0 <= min <= max, got ["
                    + minMW + ", " + maxMW + "]");
        }
        // -0.0 passe le contrôle ci-dessus mais rendrait equals faux face à 0.0 : on le ramène à 0.0.
        minMW += 0.0;
        maxMW += 0.0;
    }

    /** Consommation moyenne en jeu (pour une machine variable : constant + factor / 2). */
    public double average() {
        return (minMW + maxMW) / 2;
    }
}
