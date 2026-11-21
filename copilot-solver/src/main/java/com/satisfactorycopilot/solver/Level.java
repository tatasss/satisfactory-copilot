package com.satisfactorycopilot.solver;

/** Niveau de l'objectif lexicographique (D-03) : un critère choisi par l'appelant, ou la pénalité de surplus (L-03). */
public sealed interface Level permits Criterion, SurplusPenalty {
}
