package com.satisfactorycopilot.app.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * Plan de production (D-19). Le tableau lit {@code steps} ; le graphe prend {@code targets}, {@code rawResources},
 * {@code byProducts} et {@code steps} comme nœuds, et {@code edges} comme liens. Chaque {@code from} / {@code to}
 * d'un arc désigne exactement un nœud de ces quatre listes, par son {@code id} préfixé : {@code recipe:},
 * {@code source:}, {@code target:}, {@code surplus:}.
 * <p>
 * Unités : pièces/min pour un solide, m³/min pour un fluide. Nombres bruts, sans arrondi d'affichage.
 * <p>
 * {@code mode}, {@code scale} et {@code bottlenecks} sont toujours présents (D-72).
 *
 * @param steps étapes triées par distance à l'objectif (1 = alimente directement un objectif), ex æquo dans l'ordre
 *              du catalogue, les recettes reliées à aucun objectif en dernier (D-21)
 */
@Schema(description = "Plan de production. Nœuds du graphe : targets, rawResources, byProducts et steps ; liens :"
        + " edges. Identifiants de nœud préfixés : recipe:<RecipeId>, source:<ItemId>, target:<ItemId>,"
        + " surplus:<ItemId>. Débits en pièces/min (SOLID) ou m³/min (LIQUID, GAS).")
public record PlanResponse(
        @Schema(description = "Mode de la demande, FIXED par défaut", allowableValues = {"FIXED", "MAXIMISE"})
        String mode,
        @Schema(description = "λ : 1 pour un plan fixe atteint, < 1 pour un plan partiel, le plus grand multiple des"
                + " proportions en MAXIMISE")
        double scale,
        @Schema(description = "Contraintes qui bornent λ ; vide pour un plan fixe atteint")
        List<BottleneckDto> bottlenecks,
        @Schema(description = "Objectifs, à λ × la demande ; id = target:<ItemId>") List<NodeRateDto> targets,
        @Schema(description = "Ressources extraites de la carte, débit > 0 ; id = source:<ItemId>. L'eau extraite"
                + " par pompe est une étape (recette Synthetic_WaterExtraction_C), pas une ressource brute.")
        List<NodeRateDto> rawResources,
        @Schema(description = "Sous-produits envoyés à l'AWESOME Sink ; id = surplus:<ItemId>")
        List<ByProductDto> byProducts,
        @Schema(description = "Étapes triées par distance à l'objectif en remontant les liens (1 = alimente"
                + " directement un objectif), ex æquo dans l'ordre du catalogue ; les recettes reliées à aucun"
                + " objectif viennent en dernier. id = recipe:<RecipeId>")
        List<StepDto> steps,
        @Schema(description = "Bilans nets entre deux nœuds ; from et to désignent chacun exactement un nœud")
        List<EdgeDto> edges,
        SummaryDto summary) {

    /** Objectif ou ressource brute : un nœud du graphe avec son débit. */
    public record NodeRateDto(String id, ItemDto item, double ratePerMinute) {
    }

    /** Sous-produit envoyé à l'AWESOME Sink (D-18). */
    public record ByProductDto(String id, ItemDto item, double ratePerMinute, double sinkPointsPerMinute) {
    }

    /**
     * Étape du plan : une recette et ses machines.
     *
     * @param inputs  débits bruts consommés par toutes les machines de l'étape, dans l'ordre du jeu
     * @param outputs débits bruts produits, dans l'ordre du jeu ; {@code outputs[0]} est le produit principal (D-20)
     * @param powerMW puissance de la proposition cadencée ({@code machines.rounded} à {@code machines.clockPercent})
     */
    public record StepDto(String id, RecipeRefDto recipe, MachineRefDto machine, MachinesDto machines,
                          @Schema(description = "Puissance de la proposition cadencée, en MW") PowerDto powerMW,
                          @Schema(description = "Débits bruts consommés, dans l'ordre du jeu") List<ItemRateDto> inputs,
                          @Schema(description = "Débits bruts produits, dans l'ordre du jeu ; outputs[0] est le"
                                  + " produit principal")
                          List<ItemRateDto> outputs) {
    }

    public record RecipeRefDto(String id, String name, boolean alternate) {
    }

    /**
     * @param exact        nombre de machines à 100 % que demande le plan
     * @param rounded      proposition jouable : ⌈exact⌉ machines…
     * @param clockPercent …chacune à cette horloge, en %
     */
    public record MachinesDto(double exact, long rounded, double clockPercent) {
    }

    /** Intervalle de puissance [min, max] en MW ; min = max sauf pour les machines à puissance variable. */
    public record PowerDto(double min, double max) {
    }

    /**
     * Lien du graphe : bilan net du flux d'un item entre deux nœuds (D-20).
     *
     * @param item identifiant de l'item, non dénormalisé
     */
    public record EdgeDto(@Schema(example = "source:Desc_LiquidOil_C") String from,
                          @Schema(example = "recipe:Recipe_Plastic_C") String to,
                          @Schema(description = "Identifiant de l'item, non dénormalisé") String item,
                          double ratePerMinute) {
    }

    public record SummaryDto(MachinesSummaryDto machines, PowerSummaryDto powerMW, double sinkPointsPerMinute) {
    }

    public record MachinesSummaryDto(double exact, long rounded) {
    }

    /**
     * @param clocked     puissance de la proposition cadencée
     * @param atFullClock puissance du plan exact à 100 % d'horloge (majorant)
     */
    public record PowerSummaryDto(PowerDto clocked, PowerDto atFullClock) {
    }
}
