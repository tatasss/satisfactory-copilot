package com.satisfactorycopilot.application.factory;

/** Famille d'une machine du relevé, déduite par l'extracteur des propriétés présentes dans la sauvegarde (D-114). */
public enum MachineKind {
    /** Machine à recette (constructeur, raffinerie…). */
    PRODUCTION,
    /** Foreuse, pompe à eau, puits de pétrole, tête de fracturation (D-117). */
    EXTRACTION,
    /** Générateur d'électricité (D-124). */
    GENERATION,
    /** Consommateur sans recette, comme la pompe de pipeline (D-124). */
    CONSUMER
}
