package com.satisfactorycopilot.solver;

import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.domain.Rate;
import com.satisfactorycopilot.domain.RecipeId;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Graphe de flux d'un plan (D-01, S3-7) : nœuds recettes, sources libres, cibles et surplus ; chaque arc porte un
 * item et un débit. Il peut contenir des cycles (boucles de recettes).
 */
public record FlowGraph(List<Node> nodes, List<Edge> edges) {

    public FlowGraph {
        nodes = List.copyOf(nodes);
        edges = List.copyOf(edges);
    }

    public sealed interface Node permits RecipeNode, SourceNode, TargetNode, SurplusNode {
    }

    public record RecipeNode(RecipeId recipe) implements Node {
    }

    public record SourceNode(ItemId item) implements Node {
    }

    public record TargetNode(ItemId item) implements Node {
    }

    public record SurplusNode(ItemId item) implements Node {
    }

    public record Edge(Node from, Node to, ItemId item, Rate rate) {
    }

    /**
     * Construit le graphe d'un plan. Pour chaque item, chaque producteur (recette, source libre) alimente chaque
     * consommateur (recette, cible, surplus) au prorata : arc = production × consommation / production totale.
     * Cette décomposition est exacte (les débits de chaque nœud sont conservés) et déterministe. Nœuds : recettes,
     * sources, cibles puis surplus ; items dans l'ordre du catalogue.
     */
    static FlowGraph of(Collection<ItemId> itemOrder, List<RecipeUsage> recipes, Map<ItemId, Rate> extraction,
                        Map<ItemId, Rate> targets, Map<ItemId, Rate> surplus) {
        List<Node> nodes = new ArrayList<>();
        Map<ItemId, List<Flow>> producers = new LinkedHashMap<>();
        Map<ItemId, List<Flow>> consumers = new LinkedHashMap<>();
        for (RecipeUsage usage : recipes) {
            RecipeNode node = new RecipeNode(usage.recipe().id());
            nodes.add(node);
            NetRates.perMachine(usage.recipe()).forEach((item, net) -> {
                double rate = net * usage.machines();
                if (rate > 0) {
                    producers.computeIfAbsent(item, k -> new ArrayList<>()).add(new Flow(node, rate));
                } else if (rate < 0) {
                    consumers.computeIfAbsent(item, k -> new ArrayList<>()).add(new Flow(node, -rate));
                }
            });
        }
        extraction.forEach((item, rate) -> {
            SourceNode node = new SourceNode(item);
            nodes.add(node);
            producers.computeIfAbsent(item, k -> new ArrayList<>()).add(new Flow(node, rate.perMinute()));
        });
        itemOrder.stream().filter(targets::containsKey).forEach(item -> {
            TargetNode node = new TargetNode(item);
            nodes.add(node);
            consumers.computeIfAbsent(item, k -> new ArrayList<>()).add(new Flow(node, targets.get(item).perMinute()));
        });
        surplus.forEach((item, rate) -> {
            SurplusNode node = new SurplusNode(item);
            nodes.add(node);
            consumers.computeIfAbsent(item, k -> new ArrayList<>()).add(new Flow(node, rate.perMinute()));
        });

        List<Edge> edges = new ArrayList<>();
        for (ItemId item : itemOrder) {
            List<Flow> from = producers.getOrDefault(item, List.of());
            double total = from.stream().mapToDouble(Flow::rate).sum();
            for (Flow p : from) {
                for (Flow c : consumers.getOrDefault(item, List.of())) {
                    double rate = p.rate() * c.rate() / total;
                    if (rate > ProductionPlanner.ZERO) {
                        edges.add(new Edge(p.node(), c.node(), item, Rate.perMinute(rate)));
                    }
                }
            }
        }
        return new FlowGraph(nodes, edges);
    }

    private record Flow(Node node, double rate) {
    }
}
