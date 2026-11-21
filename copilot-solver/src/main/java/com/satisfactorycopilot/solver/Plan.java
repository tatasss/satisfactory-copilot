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
 *   <li>{@code targets} : cibles que le plan satisfait effectivement, {@code scale} × cibles de la demande ; c'est
 *       contre elles que le vérificateur contrôle les bilans ;</li>
 *   <li>{@code scale} : λ, 1 pour un plan fixe atteint, &lt; 1 pour le plan partiel d'une demande infaisable (D-13),
 *       le maximum trouvé en mode maximiser (D-14) ; {@code bottlenecks} : ce qui borne λ, vide pour un plan fixe
 *       atteint ;</li>
 *   <li>{@code extraction} par source libre et {@code surplus} par item : seuls les débits non nuls y figurent ;</li>
 *   <li>{@code objectives} : valeur de chaque niveau de l'objectif, dans l'ordre des niveaux ;</li>
 *   <li>{@code power} : celle du LP à 100 % d'horloge (majorant, D-11) et celle de la proposition cadencée (W-02),
 *       chacune en [min, max] MW.</li>
 * </ul>
 */
public record Plan(List<RecipeUsage> recipes, Map<ItemId, Rate> targets, Map<ItemId, Rate> extraction,
                   Map<ItemId, Surplus> surplus, double sinkPointsPerMinute, PlanPower power, double machines,
                   FlowGraph graph, List<Objective> objectives, double scale, List<Bottleneck> bottlenecks)
        implements PlanResult {

    public Plan {
        recipes = List.copyOf(recipes);
        targets = copy(targets);
        extraction = copy(extraction);
        surplus = copy(surplus);
        objectives = List.copyOf(objectives);
        bottlenecks = List.copyOf(bottlenecks);
    }

    private static <V> Map<ItemId, V> copy(Map<ItemId, V> map) {
        return Collections.unmodifiableMap(new LinkedHashMap<>(map));
    }
}
