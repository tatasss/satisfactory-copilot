package com.satisfactorycopilot.solver;

/** Résultat d'une planification : un plan vérifié, ou une infaisabilité expliquée. */
public sealed interface PlanResult permits Plan, Infeasible {
}
