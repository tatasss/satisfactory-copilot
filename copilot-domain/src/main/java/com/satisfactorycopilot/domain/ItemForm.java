package com.satisfactorycopilot.domain;

/**
 * Forme physique d'un item. Détermine l'unité : pièces pour SOLID, m³ pour LIQUID et GAS.
 */
public enum ItemForm {
    SOLID,
    LIQUID,
    GAS;

    public boolean isFluid() {
        return this != SOLID;
    }
}
