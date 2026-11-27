package com.satisfactorycopilot.app.planning;

import com.satisfactorycopilot.solver.Infeasible;

/** Les objectifs demandés ne sont pas atteignables ; traduit en 422 par la couche HTTP (D-22). */
public class InfeasiblePlanException extends RuntimeException {

    private final transient Infeasible infeasible;

    public InfeasiblePlanException(Infeasible infeasible) {
        // Le message anglais du solveur n'est que journalisé, jamais renvoyé tel quel (D-22).
        super(infeasible.message());
        this.infeasible = infeasible;
    }

    public Infeasible infeasible() {
        return infeasible;
    }
}
