package com.satisfactorycopilot.solver;

import com.satisfactorycopilot.domain.PowerRange;

import java.util.Objects;

/**
 * Puissance d'un plan, en MW (W-02).
 * <ul>
 *   <li>{@code atFullClock} : celle du LP, Σ n × [min, max] à 100 % d'horloge ; un majorant de la proposition (D-11) ;</li>
 *   <li>{@code clocked} : celle de la proposition « ⌈n⌉ machines à x % », Σ {@link RecipeUsage#clockedPower()}, d'après
 *       la loi de puissance de l'horloge du jeu.</li>
 * </ul>
 * La moyenne de chacune est {@link PowerRange#average()}.
 */
public record PlanPower(PowerRange atFullClock, PowerRange clocked) {

    public PlanPower {
        Objects.requireNonNull(atFullClock, "atFullClock");
        Objects.requireNonNull(clocked, "clocked");
    }
}
