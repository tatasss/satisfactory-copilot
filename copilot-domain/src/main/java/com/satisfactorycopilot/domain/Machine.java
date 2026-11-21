package com.satisfactorycopilot.domain;

import java.util.Objects;

/**
 * Machine de production (Constructor, Refinery...).
 *
 * @param powerMW consommation nominale déclarée par le jeu, <strong>à titre informatif</strong> : elle vaut 0 pour les
 *                machines à puissance variable (Particle Accelerator, Converter, Quantum Encoder). La puissance à
 *                utiliser est celle de la recette, {@link Recipe#power()} (D-10).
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
