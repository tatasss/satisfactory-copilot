package com.satisfactorycopilot.application.planning;

import java.util.List;

/**
 * Demande de plan, indépendante du protocole (D-64). Les types sont bruts ({@code String}, {@code Double},
 * {@code null} permis) : {@link PlanQueryValidator} dit ce qui manque ou ce qui est faux, champ par champ.
 *
 * @param targets            objectifs : débits en unités/min en mode {@code FIXED}, proportions en {@code MAXIMISE}
 * @param alternateRecipeIds recettes alternatives cochées une à une (D-17), {@code null} pour aucune
 * @param tier               palier atteint, {@code null} pour {@link #DEFAULT_TIER}
 * @param mode               {@code FIXED} ou {@code MAXIMISE} (D-14), {@code null} pour {@code FIXED}
 * @param resourceLimits     plafonds saisis (D-08b, D-59), {@code null} pour aucun : une source libre sans plafond
 *                           garde le maximum de la carte
 * @param mamResearchIds     recherches du MAM faites, cochées une à une (D-94), {@code null} pour aucune : elles
 *                           s'ajoutent au palier
 * @param schematicIds       progression exacte lue dans la sauvegarde (D-122), {@code null} si absente : elle remplace
 *                           {@code tier} et {@code mamResearchIds}, les envoyer avec elle est refusé. Les ids inconnus
 *                           du catalogue sont ignorés ; un schematic d'alternative n'active pas sa recette seul
 *                           ({@code alternateRecipeIds} garde ce rôle, D-34)
 */
public record PlanQuery(List<Target> targets, List<String> alternateRecipeIds, Integer tier, String mode,
                        List<Limit> resourceLimits, List<String> mamResearchIds, List<String> schematicIds) {

    /** Palier par défaut : tout le jeu hors MAM (D-17) ; les recherches du MAM s'ajoutent une à une (D-94). */
    public static final int DEFAULT_TIER = 9;

    /** Demande sans progression exacte : palier et recherches du MAM, comme avant D-122. */
    public PlanQuery(List<Target> targets, List<String> alternateRecipeIds, Integer tier, String mode,
                     List<Limit> resourceLimits, List<String> mamResearchIds) {
        this(targets, alternateRecipeIds, tier, mode, resourceLimits, mamResearchIds, null);
    }

    /** Demande sans recherche du MAM. */
    public PlanQuery(List<Target> targets, List<String> alternateRecipeIds, Integer tier, String mode,
                     List<Limit> resourceLimits) {
        this(targets, alternateRecipeIds, tier, mode, resourceLimits, null);
    }

    /** Demande en mode fixe, sans plafond saisi. */
    public PlanQuery(List<Target> targets, List<String> alternateRecipeIds, Integer tier) {
        this(targets, alternateRecipeIds, tier, null, null);
    }

    /** Un objectif : un item et son débit (ou sa proportion), par minute. */
    public record Target(String itemId, Double ratePerMinute) {
    }

    /** Un plafond : débit maximal d'extraction d'une ressource brute, par minute ; 0 = le joueur n'en a pas. */
    public record Limit(String itemId, Double ratePerMinute) {
    }
}
