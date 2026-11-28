package com.satisfactorycopilot.application.planning;

import java.util.List;

/**
 * Demande de plan, indépendante du protocole (D-64). Les types sont bruts ({@code String}, {@code Double},
 * {@code null} permis) : {@link PlanQueryValidator} dit ce qui manque ou ce qui est faux, champ par champ.
 *
 * @param targets            objectifs, en unités/min
 * @param alternateRecipeIds recettes alternatives cochées une à une (D-17), {@code null} pour aucune
 * @param tier               palier atteint, {@code null} pour {@link #DEFAULT_TIER}
 */
public record PlanQuery(List<Target> targets, List<String> alternateRecipeIds, Integer tier) {

    /** Palier par défaut : tout le jeu hors MAM (D-17). */
    public static final int DEFAULT_TIER = 9;

    /** Un objectif : un item et son débit, en unités/min. */
    public record Target(String itemId, Double ratePerMinute) {
    }
}
