package com.satisfactorycopilot.domain;

import java.util.Objects;

/**
 * Machine de production (Constructor, Refinery...).
 *
 * @param powerMW consommation à 100 % d'horloge. Vaut 0 pour les machines à puissance variable
 *                (Particle Accelerator, Converter, Quantum Encoder), dont la consommation dépend
 *                de la recette : cas à modéliser plus tard.
 */
public record Machine(MachineId id, String name, double powerMW) {

    public Machine {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(name, "name");
        if (!Double.isFinite(powerMW) || powerMW < 0) {
            throw new IllegalArgumentException("powerMW must be finite and >= 0, got " + powerMW);
        }
    }
}
