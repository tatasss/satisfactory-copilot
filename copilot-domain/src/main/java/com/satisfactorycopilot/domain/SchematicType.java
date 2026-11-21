package com.satisfactorycopilot.domain;

/**
 * Nature d'un schematic. Monde fermé : les 8 types du jeu au 2026-11-21 ; l'adaptateur rejette tout autre type.
 */
public enum SchematicType {
    /** Milestone du HUB, rattachée à un palier. */
    MILESTONE,
    /** Recherche à la MAM. */
    MAM,
    /** Recette alternative débloquée par un disque dur. */
    ALTERNATE,
    /** Déblocage scripté (conversions du Converter, événements…), sans palier clair (R-04). */
    CUSTOM,
    /** Étapes du tutoriel. */
    TUTORIAL,
    /** Achat dans la boutique AWESOME. */
    RESOURCE_SINK,
    /** Personnalisation cosmétique. */
    CUSTOMIZATION,
    /** Analyse de disque dur (choix d'alternative). */
    HARD_DRIVE
}
