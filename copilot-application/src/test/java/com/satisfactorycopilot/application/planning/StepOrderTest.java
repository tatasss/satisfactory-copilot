package com.satisfactorycopilot.application.planning;

import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.domain.Rate;
import com.satisfactorycopilot.domain.RecipeId;
import com.satisfactorycopilot.solver.FlowGraph.Edge;
import com.satisfactorycopilot.solver.FlowGraph.Node;
import com.satisfactorycopilot.solver.FlowGraph.RecipeNode;
import com.satisfactorycopilot.solver.FlowGraph.SourceNode;
import com.satisfactorycopilot.solver.FlowGraph.SurplusNode;
import com.satisfactorycopilot.solver.FlowGraph.TargetNode;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class StepOrderTest {

    private static final ItemId X = ItemId.of("Desc_X_C");

    private static RecipeId r(String name) {
        return RecipeId.of(name);
    }

    private static RecipeNode recipe(String name) {
        return new RecipeNode(r(name));
    }

    private static TargetNode target(String item) {
        return new TargetNode(ItemId.of(item));
    }

    private static Edge edge(Node from, Node to) {
        return new Edge(from, to, X, Rate.perMinute(1));
    }

    private static List<RecipeId> catalogOrder(String... names) {
        return Stream.of(names).map(RecipeId::of).toList();
    }

    @Test
    void a_linear_chain_starts_with_the_recipe_that_feeds_the_target() {
        // source → A → B → C → cible ; ordre du catalogue A, B, C : l'ordre rendu est C, B, A.
        List<Edge> edges = List.of(
                edge(new SourceNode(X), recipe("A")),
                edge(recipe("A"), recipe("B")),
                edge(recipe("B"), recipe("C")),
                edge(recipe("C"), target("T")));

        assertThat(StepOrder.of(catalogOrder("A", "B", "C"), edges)).containsExactly(r("C"), r("B"), r("A"));
    }

    @Test
    void a_cycle_terminates_and_keeps_the_shortest_distance() {
        // A → B → A forme une boucle ; B alimente la cible (distance 1), A est à distance 2.
        List<Edge> edges = List.of(
                edge(recipe("A"), recipe("B")),
                edge(recipe("B"), recipe("A")),
                edge(recipe("B"), target("T")));

        assertThat(StepOrder.of(catalogOrder("A", "B"), edges)).containsExactly(r("B"), r("A"));
    }

    @Test
    void with_two_targets_the_distance_is_the_one_to_the_closest_target() {
        // A alimente T1 (distance 1) ; B alimente A (distance 2) et T2 directement (distance 1) ; C alimente B.
        List<Edge> edges = List.of(
                edge(recipe("A"), target("T1")),
                edge(recipe("B"), recipe("A")),
                edge(recipe("B"), target("T2")),
                edge(recipe("C"), recipe("B")));

        assertThat(StepOrder.of(catalogOrder("C", "B", "A"), edges)).containsExactly(r("B"), r("A"), r("C"));
    }

    @Test
    void a_recipe_linked_to_no_target_comes_last_in_catalog_order() {
        // B et D n'absorbent qu'un sous-produit de A vers le Sink : aucun chemin vers la cible.
        List<Edge> edges = List.of(
                edge(recipe("A"), target("T")),
                edge(recipe("A"), recipe("D")),
                edge(recipe("A"), recipe("B")),
                edge(recipe("D"), new SurplusNode(X)),
                edge(recipe("B"), new SurplusNode(X)));

        assertThat(StepOrder.of(catalogOrder("B", "A", "D"), edges)).containsExactly(r("A"), r("B"), r("D"));
    }

    @Test
    void ties_are_broken_by_catalog_order() {
        List<Edge> edges = List.of(
                edge(recipe("Z"), target("T")),
                edge(recipe("M"), target("T")),
                edge(recipe("A"), target("T")));

        assertThat(StepOrder.of(catalogOrder("M", "Z", "A"), edges)).containsExactly(r("M"), r("Z"), r("A"));
    }
}
