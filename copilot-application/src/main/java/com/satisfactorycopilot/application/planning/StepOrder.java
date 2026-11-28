package com.satisfactorycopilot.application.planning;

import com.satisfactorycopilot.domain.RecipeId;
import com.satisfactorycopilot.solver.FlowGraph.Edge;
import com.satisfactorycopilot.solver.FlowGraph.Node;
import com.satisfactorycopilot.solver.FlowGraph.RecipeNode;
import com.satisfactorycopilot.solver.FlowGraph.TargetNode;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Ordre des étapes d'un plan (D-21), fonction pure.
 * <p>
 * Parcours en largeur à rebours des arcs, depuis tous les nœuds cibles à la fois : la distance d'une recette est sa
 * plus courte distance à un objectif (1 = elle alimente directement un objectif). Chaque recette n'est visitée
 * qu'une fois, ce qui termine malgré les cycles. Ex æquo dans l'ordre du catalogue ; une recette qu'aucun chemin ne
 * relie à un objectif vient après toutes les autres, dans l'ordre du catalogue.
 */
public final class StepOrder {

    private StepOrder() {
    }

    /**
     * @param recipes recettes du plan, dans l'ordre du catalogue
     * @param edges   arcs du graphe de flux du plan
     */
    public static List<RecipeId> of(List<RecipeId> recipes, List<Edge> edges) {
        Map<Node, List<Node>> producersOf = new HashMap<>();
        for (Edge edge : edges) {
            producersOf.computeIfAbsent(edge.to(), k -> new ArrayList<>()).add(edge.from());
        }

        Map<RecipeId, Integer> distance = new HashMap<>();
        Deque<Node> queue = new ArrayDeque<>();
        Map<Node, Integer> depth = new HashMap<>();
        for (Edge edge : edges) {
            if (edge.to() instanceof TargetNode && depth.putIfAbsent(edge.to(), 0) == null) {
                queue.add(edge.to());
            }
        }
        while (!queue.isEmpty()) {
            Node node = queue.poll();
            int next = depth.get(node) + 1;
            for (Node producer : producersOf.getOrDefault(node, List.of())) {
                if (producer instanceof RecipeNode(RecipeId recipe) && !distance.containsKey(recipe)) {
                    distance.put(recipe, next);
                    depth.put(producer, next);
                    queue.add(producer);
                }
            }
        }

        // Tri stable : à distance égale, l'ordre du catalogue est conservé.
        return recipes.stream()
                .sorted(Comparator.comparingInt(recipe -> distance.getOrDefault(recipe, Integer.MAX_VALUE)))
                .toList();
    }
}
