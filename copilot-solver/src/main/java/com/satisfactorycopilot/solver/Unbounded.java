package com.satisfactorycopilot.solver;

import com.satisfactorycopilot.domain.ItemId;

import java.util.List;

/**
 * Mode maximiser sans limite (R-02) : aucune ressource plafonnée ne borne λ (eau illimitée, recette sans ingrédient).
 * Jamais un plan. λ s'appliquant à toutes les cibles à la fois, il n'est non borné que si chacune peut croître sans
 * limite : {@code targets} les nomme toutes.
 */
public record Unbounded(List<ItemId> targets, String message) implements PlanResult {

    public Unbounded {
        targets = List.copyOf(targets);
    }
}
