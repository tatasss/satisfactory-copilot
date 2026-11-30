package com.satisfactorycopilot.app.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * Corps de {@code POST /api/plans} (D-17, D-71). Critères et politiques de surplus gardent les défauts du solveur.
 *
 * @param targets            objectifs, non vide, sans item en double : débits en mode {@code FIXED}, proportions en
 *                           {@code MAXIMISE}
 * @param alternateRecipeIds recettes alternatives choisies une à une ; absent = aucune
 * @param tier               palier de progression dans [0, 9] ; absent = 9
 * @param mode               {@code FIXED} ou {@code MAXIMISE} ; absent = {@code FIXED}. Un texte, pas une énumération,
 *                           pour qu'une valeur fausse reçoive le message français du validateur
 * @param resourceLimits     plafonds saisis, dans les deux modes ; absent = le maximum de la carte pour chaque source
 * @param mamResearchIds     recherches du MAM faites, cochées une à une (D-94) ; absent = aucune
 * @param schematicIds       progression exacte lue dans la sauvegarde (D-122), exclusive de {@code tier} et
 *                           {@code mamResearchIds} ; absent = progression donnée par ceux-ci
 */
@Schema(description = "Une propriété inconnue est rejetée (400)")
public record PlanRequestDto(
        @Schema(description = "Objectifs, non vide, sans item en double", requiredMode = Schema.RequiredMode.REQUIRED)
        List<TargetDto> targets,
        @Schema(description = "Recettes alternatives choisies ; absent = aucune")
        List<String> alternateRecipeIds,
        @Schema(description = "Palier de progression, de 0 à 9 ; absent = 9", minimum = "0", maximum = "9")
        Integer tier,
        @Schema(description = "FIXED : les objectifs sont des débits à atteindre. MAXIMISE : ce sont des proportions,"
                + " et le plan est le plus grand multiple (scale) que les plafonds permettent ; absent = FIXED",
                allowableValues = {"FIXED", "MAXIMISE"})
        String mode,
        @Schema(description = "Plafonds d'extraction des sources libres (GET /api/resources), dans les deux modes ;"
                + " une source sans plafond garde le maximum de la carte")
        List<ResourceLimitDto> resourceLimits,
        @Schema(description = "Recherches du MAM faites (GET /api/mam-research), ajoutées au palier ; une recherche ne"
                + " débloque pas celles qui la précèdent dans son arbre ; absent = aucune")
        List<String> mamResearchIds,
        @Schema(description = "Progression exacte lue dans la sauvegarde (schematics achetés, D-122) : remplace `tier` et"
                + " `mamResearchIds`, que l'on ne peut pas envoyer avec lui ; les recettes disponibles sont celles de sa"
                + " fermeture sur les accords. Un id inconnu du catalogue est ignoré. Une alternative de disque dur"
                + " reste à cocher dans `alternateRecipeIds` ; absent = progression donnée par `tier` et"
                + " `mamResearchIds`")
        List<String> schematicIds) {

    /** Palier par défaut : toute la progression du jeu (D-17). */
    public static final int DEFAULT_TIER = 9;

    /** Requête en mode fixe, sans plafond : celle d'avant D-71. */
    public PlanRequestDto(List<TargetDto> targets, List<String> alternateRecipeIds, Integer tier) {
        this(targets, alternateRecipeIds, tier, null, null, null, null);
    }

    /** Requête sans recherche du MAM : celle d'avant D-94. */
    public PlanRequestDto(List<TargetDto> targets, List<String> alternateRecipeIds, Integer tier, String mode,
                          List<ResourceLimitDto> resourceLimits) {
        this(targets, alternateRecipeIds, tier, mode, resourceLimits, null, null);
    }

    /** Requête sans progression exacte : celle d'avant D-122. */
    public PlanRequestDto(List<TargetDto> targets, List<String> alternateRecipeIds, Integer tier, String mode,
                          List<ResourceLimitDto> resourceLimits, List<String> mamResearchIds) {
        this(targets, alternateRecipeIds, tier, mode, resourceLimits, mamResearchIds, null);
    }
}
