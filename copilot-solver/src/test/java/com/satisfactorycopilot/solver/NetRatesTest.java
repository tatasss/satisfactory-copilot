package com.satisfactorycopilot.solver;

import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.Progression;
import com.satisfactorycopilot.domain.Rate;
import com.satisfactorycopilot.domain.RecipeId;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static com.satisfactorycopilot.solver.Fixture.id;
import static com.satisfactorycopilot.solver.Fixture.of;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Coefficient net unique par recette et par item (R-09). */
class NetRatesTest {

    /** Loop : 2 A + 1 B → 3 A en 6 s, soit A 20/min consommé et 30/min produit, B 10/min consommé. */
    static GameCatalog loop() {
        return new Fixture().raw("B").solid("A", 1)
                .recipe("Recipe_Seed_C", 2, of("B", 1), of("A", 1))
                .recipe("Recipe_Loop_C", 6, of("A", 2, "B", 1), of("A", 3))
                .build();
    }

    @Test
    void an_item_both_consumed_and_produced_has_one_net_coefficient() {
        var recipe = loop().recipe(RecipeId.of("Recipe_Loop_C")).orElseThrow();

        Map<com.satisfactorycopilot.domain.ItemId, Double> net = NetRates.perMachine(recipe);

        assertThat(net).containsOnlyKeys(id("A"), id("B"));
        assertThat(net.get(id("A"))).isCloseTo(10, within(1e-9));
        assertThat(net.get(id("B"))).isCloseTo(-10, within(1e-9));
    }

    @Test
    void the_planner_uses_the_net_coefficient() {
        // 10 A/min : Loop × 1 (net +10 A, −10 B) et Seed × 1/3 (+10 A, −10 B) coûtent tous deux 10 B ; quel que
        // soit le mélange, B extrait = A produit = 10/min.
        Plan plan = ProductionPlannerTest.plan(loop(), PlanRequest.of(Map.of(id("A"), Rate.perMinute(10)),
                Progression.of(), ProductionPlannerTest.maxima("B", 1000)));

        assertThat(plan.extraction().get(id("B")).perMinute()).isCloseTo(10, within(1e-6));
    }
}
