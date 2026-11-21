package com.satisfactorycopilot.solver;

import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.domain.Progression;
import com.satisfactorycopilot.domain.Rate;
import com.satisfactorycopilot.domain.RecipeId;
import com.satisfactorycopilot.solver.FlowGraph.Edge;
import com.satisfactorycopilot.solver.FlowGraph.Node;
import com.satisfactorycopilot.solver.FlowGraph.RecipeNode;
import com.satisfactorycopilot.solver.FlowGraph.SourceNode;
import com.satisfactorycopilot.solver.FlowGraph.SurplusNode;
import com.satisfactorycopilot.solver.FlowGraph.TargetNode;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static com.satisfactorycopilot.solver.Fixture.id;
import static com.satisfactorycopilot.solver.Fixture.of;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Graphe de flux d'un plan (D-01, S3-7, S-08). */
class FlowGraphTest {

    static RecipeNode recipe(String id) {
        return new RecipeNode(RecipeId.of(id));
    }

    static double flow(FlowGraph graph, Node from, Node to, ItemId item) {
        return graph.edges().stream().filter(e -> e.from().equals(from) && e.to().equals(to) && e.item().equals(item))
                .mapToDouble(e -> e.rate().perMinute()).sum();
    }

    /** Pour chaque nœud recette et chaque item, les arcs entrants (sortants) somment sa consommation (production). */
    static void assertConserved(Plan plan) {
        for (RecipeUsage usage : plan.recipes()) {
            Map<ItemId, Double> in = new HashMap<>();
            Map<ItemId, Double> out = new HashMap<>();
            RecipeNode node = new RecipeNode(usage.recipe().id());
            for (Edge e : plan.graph().edges()) {
                if (e.to().equals(node)) in.merge(e.item(), e.rate().perMinute(), Double::sum);
                if (e.from().equals(node)) out.merge(e.item(), e.rate().perMinute(), Double::sum);
            }
            NetRates.perMachine(usage.recipe()).forEach((item, net) -> {
                double expected = Math.abs(net * usage.machines());
                assertThat((net > 0 ? out : in).getOrDefault(item, 0.0)).as(usage.recipe().id() + " " + item)
                        .isCloseTo(expected, within(1e-6));
            });
        }
    }

    @Test
    void links_sources_recipes_targets_and_surplus() {
        // Chaîne de plans_a_linear_chain, plus un Slag sinkable en sous-produit de la fonderie.
        GameCatalog catalog = new Fixture().raw("Ore").solid("Ingot", 2).solid("Plate", 6).solid("Slag", 1)
                .recipe("Recipe_Ingot_C", 2, of("Ore", 1), of("Ingot", 1, "Slag", 1))
                .recipe("Recipe_Plate_C", 6, of("Ingot", 3), of("Plate", 2))
                .build();

        Plan plan = ProductionPlannerTest.plan(catalog, PlanRequest.of(Map.of(id("Plate"), Rate.perMinute(50)),
                Progression.of(), ProductionPlannerTest.maxima("Ore", 1000)));
        FlowGraph graph = plan.graph();

        assertThat(flow(graph, new SourceNode(id("Ore")), recipe("Recipe_Ingot_C"), id("Ore"))).isCloseTo(75, within(1e-6));
        assertThat(flow(graph, recipe("Recipe_Ingot_C"), recipe("Recipe_Plate_C"), id("Ingot"))).isCloseTo(75, within(1e-6));
        assertThat(flow(graph, recipe("Recipe_Plate_C"), new TargetNode(id("Plate")), id("Plate"))).isCloseTo(50, within(1e-6));
        assertThat(flow(graph, recipe("Recipe_Ingot_C"), new SurplusNode(id("Slag")), id("Slag"))).isCloseTo(75, within(1e-6));
        assertThat(graph.edges()).hasSize(4);
        assertThat(graph.nodes()).containsExactly(recipe("Recipe_Ingot_C"), recipe("Recipe_Plate_C"),
                new SourceNode(id("Ore")), new TargetNode(id("Plate")), new SurplusNode(id("Slag")));
        assertConserved(plan);
    }

    @Test
    void represents_a_recipe_loop_as_a_cycle() {
        // Boucle Recycled Plastic ↔ Rubber (2 s par cycle) : RecPlastic 1 Rubber + 1 Fuel → 2 Plastic,
        // RecRubber 1 Plastic + 1 Fuel → 2 Rubber ; Rubber standard (1 Oil → 1 Rubber) sert d'entrée, mais Oil est
        // rare. 30 Plastic/min : 60p − 30r = 30 et 60r − 30p = 0, donc p = 2/3 et r = 1/3 ; RecPlastic produit
        // 40 Plastic/min, dont 10 vers RecRubber et 30 vers la cible ; RecRubber renvoie 20 Rubber/min.
        GameCatalog catalog = new Fixture().raw("Oil").raw("Fuel").solid("Rubber", 1).solid("Plastic", 1)
                .recipe("Recipe_Rubber_C", 2, of("Oil", 1), of("Rubber", 1))
                .recipe("Recipe_RecPlastic_C", 2, of("Rubber", 1, "Fuel", 1), of("Plastic", 2))
                .recipe("Recipe_RecRubber_C", 2, of("Plastic", 1, "Fuel", 1), of("Rubber", 2))
                .build();

        Plan plan = ProductionPlannerTest.plan(catalog, PlanRequest.of(Map.of(id("Plastic"), Rate.perMinute(30)),
                Progression.of(), ProductionPlannerTest.maxima("Oil", 100, "Fuel", 100_000)));
        FlowGraph graph = plan.graph();

        assertThat(flow(graph, recipe("Recipe_RecPlastic_C"), recipe("Recipe_RecRubber_C"), id("Plastic"))).isCloseTo(10, within(1e-6));
        assertThat(flow(graph, recipe("Recipe_RecRubber_C"), recipe("Recipe_RecPlastic_C"), id("Rubber"))).isCloseTo(20, within(1e-6));
        assertThat(flow(graph, recipe("Recipe_RecPlastic_C"), new TargetNode(id("Plastic")), id("Plastic"))).isCloseTo(30, within(1e-6));
        assertConserved(plan);
    }
}
