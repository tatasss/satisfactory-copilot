package com.satisfactorycopilot.app.planning;

import com.satisfactorycopilot.app.api.dto.InfeasibleDto;

/** Les objectifs demandés ne sont pas atteignables ; traduit en 422 par la couche HTTP (D-22). */
public class InfeasiblePlanException extends RuntimeException {

    private final transient InfeasibleDto infeasible;

    /**
     * @param solverMessage message anglais du solveur : seulement journalisé, jamais renvoyé tel quel (D-22)
     */
    public InfeasiblePlanException(InfeasibleDto infeasible, String solverMessage) {
        super(solverMessage);
        this.infeasible = infeasible;
    }

    public InfeasibleDto infeasible() {
        return infeasible;
    }
}
