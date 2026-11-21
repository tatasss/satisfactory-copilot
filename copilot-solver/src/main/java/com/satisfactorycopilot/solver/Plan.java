package com.satisfactorycopilot.solver;

import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.domain.Rate;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Plan de production vérifié (D-11, D-16).
 * <ul>
 *   <li>{@code recipes} : dans l'ordre du catalogue ;</li>
 *   <li>{@code targets} : cibles que le plan satisfait effectivement (en T1, celles de la demande ; en T3, λ × cibles
 *       ou le mode maximiser) ; c'est contre elles que le vérificateur contrôle les bilans ;</li>
 *   <li>{@code extraction} par source libre et {@code surplus} par item : seuls les débits non nuls y figurent ;</li>
 *   <li>{@code objectives} : valeur de chaque niveau de l'objectif, dans l'ordre des niveaux ;</li>
 *   <li>puissance moyenne au sens de {@link com.satisfactorycopilot.domain.PowerRange#average()}, à 100 % d'horloge
 *       (majorant, D-11).</li>
 * </ul>
 */
public record Plan(List<RecipeUsage> recipes, Map<ItemId, Rate> targets, Map<ItemId, Rate> extraction,
                   Map<ItemId, Surplus> surplus, double sinkPointsPerMinute, double averagePowerMW, double machines,
                   FlowGraph graph, List<Objective> objectives) implements PlanResult {

    public Plan {
        recipes = List.copyOf(recipes);
        targets = copy(targets);
        extraction = copy(extraction);
        surplus = copy(surplus);
        objectives = List.copyOf(objectives);
    }

    private static <V> Map<ItemId, V> copy(Map<ItemId, V> map) {
        return Collections.unmodifiableMap(new LinkedHashMap<>(map));
    }
}
