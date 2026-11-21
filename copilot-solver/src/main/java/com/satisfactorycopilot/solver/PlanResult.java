package com.satisfactorycopilot.solver;

/** Résultat d'une planification : un plan vérifié, une infaisabilité expliquée, ou un maximum illimité. */
public sealed interface PlanResult permits Plan, Infeasible, Unbounded {
}
