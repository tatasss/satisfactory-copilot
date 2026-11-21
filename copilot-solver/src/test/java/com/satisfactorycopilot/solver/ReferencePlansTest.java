package com.satisfactorycopilot.solver;

import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.Progression;
import com.satisfactorycopilot.domain.Rate;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static com.satisfactorycopilot.solver.Fixture.id;
import static com.satisfactorycopilot.solver.Fixture.of;
import static com.satisfactorycopilot.solver.ProductionPlannerTest.maxima;
import static com.satisfactorycopilot.solver.ProductionPlannerTest.plan;
import static com.satisfactorycopilot.solver.ProductionPlannerTest.usage;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * Tests de référence (S-10, R-01) : vraies recettes du jeu (relevé du 2026-11-21, fluides en m³), plans calculés
 * à la main ci-dessous. Débit par machine = quantité × 60 / durée du cycle.
 */
class ReferencePlansTest {

    static final double EPS = 1e-6;

    /** Recettes de raffinerie réelles ; Petroleum Coke au palier {@code cokeTier}. */
    static Fixture refinery(int cokeTier) {
        return new Fixture().rawFluid("LiquidOil").fluid("HeavyOilResidue").fluid("LiquidFuel")
                .solid("Plastic", 75).solid("Rubber", 60).solid("PetroleumCoke", 20)
                // 3 Oil → 2 Plastic + 1 HOR en 6 s : Oil 30, Plastic 20, HOR 10 par minute.
                .recipe("Recipe_Plastic_C", 6, of("LiquidOil", 3), of("Plastic", 2, "HeavyOilResidue", 1))
                // 3 Oil → 2 Rubber + 2 HOR en 6 s : Oil 30, Rubber 20, HOR 20.
                .recipe("Recipe_Rubber_C", 6, of("LiquidOil", 3), of("Rubber", 2, "HeavyOilResidue", 2))
                // 6 HOR → 4 Fuel en 6 s : HOR 60, Fuel 40.
                .recipe("Recipe_ResidualFuel_C", 6, of("HeavyOilResidue", 6), of("LiquidFuel", 4))
                // 4 HOR → 12 Coke en 6 s : HOR 40, Coke 120.
                .recipe("Recipe_PetroleumCoke_C", 6, of("HeavyOilResidue", 4), of("PetroleumCoke", 12), cokeTier);
    }

    @Test
    void plastic_needs_a_recipe_that_consumes_its_heavy_oil_residue() {
        // 20 Plastic/min : Plastic × 1, soit 30 Oil et 10 HOR/min. Le HOR (fluide) doit être consommé ; le
        // Fuel tiré du HOR aussi, et rien ne le consomme ici : seul le Coke convient. Coke × 10/40 = 0,25, qui
        // sort 30 Coke/min, sinkables à 20 points : 600 points/min.
        GameCatalog catalog = refinery(1).build();
        Map<com.satisfactorycopilot.domain.ItemId, Rate> target = Map.of(id("Plastic"), Rate.perMinute(20));

        PlanResult withoutCoke = new ProductionPlanner().plan(catalog,
                PlanRequest.of(target, Progression.of(), maxima("LiquidOil", 12_600)));
        Plan plan = plan(catalog, PlanRequest.of(target, Progression.of(Fixture.tierSchematic(1)),
                maxima("LiquidOil", 12_600)));

        assertThat(withoutCoke).isInstanceOfSatisfying(Infeasible.class,
                i -> assertThat(i.reason()).isEqualTo(Infeasible.Reason.LP_INFEASIBLE));
        assertThat(usage(plan, "Recipe_Plastic_C").machines()).isCloseTo(1, within(EPS));
        assertThat(usage(plan, "Recipe_PetroleumCoke_C").machines()).isCloseTo(0.25, within(EPS));
        assertThat(plan.extraction().get(id("LiquidOil")).perMinute()).isCloseTo(30, within(EPS));
        assertThat(plan.surplus().get(id("PetroleumCoke")).rate().perMinute()).isCloseTo(30, within(EPS));
        assertThat(plan.sinkPointsPerMinute()).isCloseTo(600, within(EPS));
    }

    @Test
    void rubber_through_the_recycled_plastic_and_rubber_loop() {
        // Recettes réelles en 12 s. Recycled Plastic : 6 Rubber + 6 Fuel → 12 Plastic (Rubber 30, Fuel 30,
        // Plastic 60). Recycled Rubber : 6 Plastic + 6 Fuel → 12 Rubber (Plastic 30, Fuel 30, Rubber 60).
        // Sans Coke (palier 1, hors progression). Machines : a Plastic, b Rubber, f ResidualFuel, p RecPlastic, r RecRubber ; 60 Rubber/min.
        //   Plastic : 20a + 60p − 30r = 0     Rubber : 20b − 30p + 60r = 60
        //   HOR : 10a + 20b = 60f             Fuel : 40f = 30p + 30r, donc f = 0,75 (p + r)
        // Donc a = 1,5r − 3p, b = 3,75p + 1,5r, 45p + 90r = 60, et Oil = 30 (a + b) = 22,5p + 90r = 60 − 22,5p.
        // On maximise p sous a ≥ 0 (r ≥ 2p) : p = 4/15, r = 8/15, a = 0, b = 1,8, f = 0,6 ; Oil = 54/min.
        GameCatalog catalog = refinery(1)
                .recipe("Recipe_Alternate_Plastic_1_C", 12, of("Rubber", 6, "LiquidFuel", 6), of("Plastic", 12))
                .recipe("Recipe_Alternate_RecycledRubber_C", 12, of("Plastic", 6, "LiquidFuel", 6), of("Rubber", 12))
                .build();
        PlanRequest request = PlanRequest.of(Map.of(id("Rubber"), Rate.perMinute(60)), Progression.of(),
                maxima("LiquidOil", 12_600));

        Plan plan = plan(catalog, request);

        assertThat(plan.extraction().get(id("LiquidOil")).perMinute()).isCloseTo(54, within(EPS));
        assertThat(usage(plan, "Recipe_Rubber_C").machines()).isCloseTo(1.8, within(EPS));
        assertThat(usage(plan, "Recipe_ResidualFuel_C").machines()).isCloseTo(0.6, within(EPS));
        assertThat(usage(plan, "Recipe_Alternate_Plastic_1_C").machines()).isCloseTo(4.0 / 15, within(EPS));
        assertThat(usage(plan, "Recipe_Alternate_RecycledRubber_C").machines()).isCloseTo(8.0 / 15, within(EPS));
        assertThat(plan.recipes()).extracting(u -> u.recipe().id().value()).doesNotContain("Recipe_Plastic_C");
        assertThat(plan.surplus()).isEmpty();
    }

    @Test
    void ten_computers_with_standard_recipes() {
        // Computer : 4 CB + 8 Cable + 16 Plastic → 1 en 24 s (CB 10, Cable 20, Plastic 40, Computer 2,5).
        //   10 Computers/min → 4 machines : CB 40, Cable 80, Plastic 160.
        // Circuit Board : 2 Sheet + 4 Plastic → 1 en 8 s (Sheet 15, Plastic 30, CB 7,5) → 16/3 : Sheet 80, Plastic 160.
        // Cable : 2 Wire → 1 en 2 s (Wire 60, Cable 30) → 8/3 : Wire 160.
        // Wire : 1 Ingot → 2 en 4 s (Ingot 15, Wire 30) → 16/3 : Ingot 80.
        // Copper Sheet : 2 Ingot → 1 en 6 s (Ingot 20, Sheet 10) → 8 : Ingot 160.
        // Copper Ingot : 1 Ore → 1 en 2 s → 240/30 = 8 : Ore 240.
        // Plastic : 320/20 = 16 machines, Oil 480, HOR 160 → Coke 160/40 = 4 machines, 480 Coke en surplus.
        // Total : 4 + 16/3 + 8/3 + 16/3 + 8 + 8 + 16 + 4 = 160/3 machines.
        GameCatalog catalog = refinery(0).raw("OreCopper").solid("CopperIngot", 6).solid("CopperSheet", 24)
                .solid("Wire", 6).solid("Cable", 24).solid("CircuitBoard", 696).solid("Computer", 8352)
                .recipe("Recipe_IngotCopper_C", 2, of("OreCopper", 1), of("CopperIngot", 1))
                .recipe("Recipe_CopperSheet_C", 6, of("CopperIngot", 2), of("CopperSheet", 1))
                .recipe("Recipe_Wire_C", 4, of("CopperIngot", 1), of("Wire", 2))
                .recipe("Recipe_Cable_C", 2, of("Wire", 2), of("Cable", 1))
                .recipe("Recipe_CircuitBoard_C", 8, of("CopperSheet", 2, "Plastic", 4), of("CircuitBoard", 1))
                .recipe("Recipe_Computer_C", 24, of("CircuitBoard", 4, "Cable", 8, "Plastic", 16), of("Computer", 1))
                .build();

        Plan plan = plan(catalog, PlanRequest.of(Map.of(id("Computer"), Rate.perMinute(10)), Progression.of(),
                maxima("LiquidOil", 12_600, "OreCopper", 36_900)));

        assertThat(usage(plan, "Recipe_Computer_C").machines()).isCloseTo(4, within(EPS));
        assertThat(usage(plan, "Recipe_CircuitBoard_C").machines()).isCloseTo(16.0 / 3, within(EPS));
        assertThat(usage(plan, "Recipe_Plastic_C").machines()).isCloseTo(16, within(EPS));
        assertThat(usage(plan, "Recipe_PetroleumCoke_C").machines()).isCloseTo(4, within(EPS));
        assertThat(plan.extraction().get(id("OreCopper")).perMinute()).isCloseTo(240, within(EPS));
        assertThat(plan.extraction().get(id("LiquidOil")).perMinute()).isCloseTo(480, within(EPS));
        assertThat(plan.surplus()).containsOnlyKeys(id("PetroleumCoke"));
        assertThat(plan.surplus().get(id("PetroleumCoke")).rate().perMinute()).isCloseTo(480, within(EPS));
        assertThat(plan.machines()).isCloseTo(160.0 / 3, within(EPS));
    }
}
