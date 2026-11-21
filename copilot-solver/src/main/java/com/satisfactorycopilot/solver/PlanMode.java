package com.satisfactorycopilot.solver;

/** Mode d'une demande (D-14). */
public enum PlanMode {
    /** Atteindre les cibles ; si c'est impossible, la plus grande fraction uniforme λ ∈ [0, 1] et ses goulots (D-13). */
    FIXED,
    /** Les cibles sont des proportions : λ est maximisé sans borne supérieure (« combien au maximum ? »). */
    MAXIMISE
}
