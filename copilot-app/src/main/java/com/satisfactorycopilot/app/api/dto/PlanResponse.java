package com.satisfactorycopilot.app.api.dto;

import java.util.List;

/**
 * Plan de production (D-19). Le tableau lit {@code steps} ; le graphe prend {@code targets}, {@code rawResources},
 * {@code byProducts} et {@code steps} comme nœuds, et {@code edges} comme liens. Chaque {@code from} / {@code to}
 * d'un arc désigne exactement un nœud de ces quatre listes, par son {@code id} préfixé : {@code recipe:},
 * {@code source:}, {@code target:}, {@code surplus:}.
 * <p>
 * Unités : pièces/min pour un solide, m³/min pour un fluide. Nombres bruts, sans arrondi d'affichage.
 *
 * @param steps étapes triées par distance à l'objectif (1 = alimente directement un objectif), ex æquo dans l'ordre
 *              du catalogue, les recettes reliées à aucun objectif en dernier (D-21)
 */
public record PlanResponse(List<NodeRateDto> targets, List<NodeRateDto> rawResources, List<ByProductDto> byProducts,
                           List<StepDto> steps, List<EdgeDto> edges, SummaryDto summary) {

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
                          PowerDto powerMW, List<ItemRateDto> inputs, List<ItemRateDto> outputs) {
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
    public record EdgeDto(String from, String to, String item, double ratePerMinute) {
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
