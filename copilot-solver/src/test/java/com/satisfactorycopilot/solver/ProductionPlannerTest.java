package com.satisfactorycopilot.solver;

import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.domain.Progression;
import com.satisfactorycopilot.domain.Rate;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static com.satisfactorycopilot.solver.Fixture.id;
import static com.satisfactorycopilot.solver.Fixture.of;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.within;

/** Solveur, étape 3, T1c : un critère (ressources pondérées), cibles fixes, surplus par défaut. */
class ProductionPlannerTest {

    static final double EPS = 1e-6;

    /** Minerai → lingot (1 → 1 en 2 s : 30/min) → plaque (3 → 2 en 6 s : 30 lingots/min → 20 plaques/min). */
    static Fixture ironChain() {
        return new Fixture().raw("Ore").solid("Ingot", 2).solid("Plate", 6)
                .recipe("Recipe_Ingot_C", 2, of("Ore", 1), of("Ingot", 1))
                .recipe("Recipe_Plate_C", 6, of("Ingot", 3), of("Plate", 2));
    }

    static Map<ItemId, Rate> maxima(Object... nameAndMax) {
        Map<ItemId, Rate> maxima = new java.util.LinkedHashMap<>();
        for (int i = 0; i < nameAndMax.length; i += 2) {
            maxima.put(id((String) nameAndMax[i]), Rate.perMinute(((Number) nameAndMax[i + 1]).doubleValue()));
        }
        return maxima;
    }

    static Plan plan(GameCatalog catalog, PlanRequest request) {
        PlanResult result = new ProductionPlanner().plan(catalog, request);
        assertThat(result).isInstanceOf(Plan.class);
        return (Plan) result;
    }

    static RecipeUsage usage(Plan plan, String recipe) {
        return plan.recipes().stream().filter(u -> u.recipe().id().value().equals(recipe)).findFirst().orElseThrow();
    }

    @Test
    void plans_a_linear_chain() {
        // 50 plaques/min : 50/20 = 2,5 machines de plaques, qui consomment 75 lingots/min ;
        // 75/30 = 2,5 fonderies, qui consomment 75 minerais/min. Puissance moyenne : 5 × 4 MW = 20 MW.
        GameCatalog catalog = ironChain().build();

        Plan plan = plan(catalog, PlanRequest.of(Map.of(id("Plate"), Rate.perMinute(50)), Progression.of(),
                maxima("Ore", 1000)));

        assertThat(usage(plan, "Recipe_Plate_C").machines()).isCloseTo(2.5, within(EPS));
        assertThat(usage(plan, "Recipe_Ingot_C").machines()).isCloseTo(2.5, within(EPS));
        assertThat(usage(plan, "Recipe_Plate_C").roundedMachines()).isEqualTo(3);
        assertThat(usage(plan, "Recipe_Plate_C").clockPercent()).isEqualTo(83.3334);
        assertThat(plan.extraction().get(id("Ore")).perMinute()).isCloseTo(75, within(EPS));
        assertThat(plan.power().atFullClock().average()).isCloseTo(20, within(EPS));
        assertThat(plan.machines()).isCloseTo(5, within(EPS));
    }

    /** Deux recettes de lingot : depuis Ore ou depuis Rare, 1 → 1 en 2 s. */
    static GameCatalog twoIngotRecipes(int rareTier) {
        return twoIngotFixture(rareTier).build();
    }

    static Fixture twoIngotFixture(int rareTier) {
        return new Fixture().raw("Ore").raw("Rare").solid("Ingot", 2)
                .recipe("Recipe_FromOre_C", 2, of("Ore", 1), of("Ingot", 1))
                .recipe("Recipe_FromRare_C", 2, of("Rare", 1), of("Ingot", 1), rareTier);
    }

    @Test
    void prefers_the_recipe_that_consumes_the_least_weighted_resources() {
        // Poids = 1 / maximum : la ressource la plus rare de la carte coûte le plus cher.
        GameCatalog catalog = twoIngotRecipes(0);
        Map<ItemId, Rate> target = Map.of(id("Ingot"), Rate.perMinute(30));

        Plan oreIsCommon = plan(catalog, PlanRequest.of(target, Progression.of(), maxima("Ore", 1000, "Rare", 10)));
        Plan oreIsRare = plan(catalog, PlanRequest.of(target, Progression.of(), maxima("Ore", 10, "Rare", 1000)));

        assertThat(oreIsCommon.recipes()).extracting(u -> u.recipe().id().value()).containsExactly("Recipe_FromOre_C");
        assertThat(oreIsRare.recipes()).extracting(u -> u.recipe().id().value()).containsExactly("Recipe_FromRare_C");
    }

    /** 1 Ore → 1 Ingot + 1 Slag (solide, 3 points) en 2 s. */
    static GameCatalog slagByProduct() {
        return new Fixture().raw("Ore").solid("Ingot", 2).solid("Slag", 3)
                .recipe("Recipe_Split_C", 2, of("Ore", 1), of("Ingot", 1, "Slag", 1))
                .build();
    }

    /**
     * Refine : 1 Ore → 1 Ingot + 1 Residue (fluide, non sinkable) en 2 s. Burn : 1 Residue + 1 Ore → 1 Junk en 2 s,
     * seule recette qui consomme le résidu, au prix de minerai.
     */
    static GameCatalog residueByProduct() {
        return new Fixture().raw("Ore").solid("Ingot", 2).fluid("Residue").solid("Junk", 1)
                .recipe("Recipe_Refine_C", 2, of("Ore", 1), of("Ingot", 1, "Residue", 1))
                .recipe("Recipe_Burn_C", 2, of("Residue", 1, "Ore", 1), of("Junk", 1))
                .build();
    }

    @Test
    void a_sinkable_by_product_may_stay_as_surplus_with_its_sink_points() {
        // 30 lingots/min = 1 machine : 30 Slag/min en surplus, 30 × 3 = 90 points/min.
        Plan plan = plan(slagByProduct(), PlanRequest.of(Map.of(id("Ingot"), Rate.perMinute(30)), Progression.of(),
                maxima("Ore", 1000)));

        assertThat(plan.surplus().get(id("Slag")).rate().perMinute()).isCloseTo(30, within(EPS));
        assertThat(plan.sinkPointsPerMinute()).isCloseTo(90, within(EPS));
    }

    @Test
    void a_non_sinkable_by_product_must_be_consumed() {
        // 30 lingots/min : Refine × 1 sort 30 résidus/min, que Burn × 1 doit consommer (+30 minerais/min) :
        // 60 minerais/min au total, 30 Junk/min en surplus.
        Plan plan = plan(residueByProduct(), PlanRequest.of(Map.of(id("Ingot"), Rate.perMinute(30)),
                Progression.of(), maxima("Ore", 1000)));

        assertThat(usage(plan, "Recipe_Burn_C").machines()).isCloseTo(1, within(EPS));
        assertThat(plan.extraction().get(id("Ore")).perMinute()).isCloseTo(60, within(EPS));
        assertThat(plan.surplus()).doesNotContainKey(id("Residue"));
    }

    @Test
    void a_surplus_override_changes_the_default_policy() {
        Map<ItemId, Rate> target = Map.of(id("Ingot"), Rate.perMinute(30));
        // ALLOWED sur le résidu : plus besoin de Burn, 30 minerais/min suffisent.
        Plan allowed = plan(residueByProduct(), PlanRequest.of(target, Progression.of(), maxima("Ore", 1000))
                .withSurplus(id("Residue"), SurplusPolicy.ALLOWED));
        // FORBIDDEN sur le Slag sinkable : rien ne le consomme, aucun plan possible.
        PlanResult forbidden = new ProductionPlanner().plan(slagByProduct(),
                PlanRequest.of(target, Progression.of(), maxima("Ore", 1000)).withSurplus(id("Slag"), SurplusPolicy.FORBIDDEN));

        assertThat(allowed.recipes()).extracting(u -> u.recipe().id().value()).containsExactly("Recipe_Refine_C");
        assertThat(allowed.surplus().get(id("Residue")).rate().perMinute()).isCloseTo(30, within(EPS));
        assertThat(forbidden).isInstanceOfSatisfying(Infeasible.class,
                i -> assertThat(i.reason()).isEqualTo(Infeasible.Reason.LP_INFEASIBLE));
    }

    @Test
    void a_free_source_never_has_a_surplus() {
        // S3-4 : Crush (1 Rock → 1 Ingot + 1 Ore) est la seule recette de lingot ; Ore, source libre sinkable, n'a
        // aucun consommateur. Une source libre n'ayant jamais de surplus, aucun plan n'est possible, et une
        // surcharge ALLOWED sur elle contredit la règle : elle est refusée.
        GameCatalog catalog = new Fixture().raw("Rock").raw("Ore").solid("Ingot", 2)
                .recipe("Recipe_Crush_C", 2, of("Rock", 1), of("Ingot", 1, "Ore", 1))
                .build();
        PlanRequest request = PlanRequest.of(Map.of(id("Ingot"), Rate.perMinute(30)), Progression.of(),
                maxima("Rock", 1000, "Ore", 1000));

        assertThat(new ProductionPlanner().plan(catalog, request)).isInstanceOfSatisfying(Infeasible.class,
                i -> assertThat(i.reason()).isEqualTo(Infeasible.Reason.LP_INFEASIBLE));
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new ProductionPlanner().plan(catalog, request.withSurplus(id("Ore"), SurplusPolicy.ALLOWED)))
                .withMessageContaining("Desc_Ore_C");
    }

    @Test
    void an_extraction_cap_is_respected() {
        // Ore est la moins chère, mais plafonnée à 10/min : 10 lingots depuis Ore, les 20 autres depuis Rare.
        Plan plan = plan(twoIngotRecipes(0), PlanRequest.of(Map.of(id("Ingot"), Rate.perMinute(30)), Progression.of(),
                maxima("Ore", 1000, "Rare", 100)).withCap(id("Ore"), Rate.perMinute(10)));

        assertThat(plan.extraction().get(id("Ore")).perMinute()).isCloseTo(10, within(EPS));
        assertThat(plan.extraction().get(id("Rare")).perMinute()).isCloseTo(20, within(EPS));
    }

    @Test
    void a_cap_too_low_makes_the_plan_infeasible() {
        // 50 plaques/min demandent 75 minerais/min (voir plans_a_linear_chain).
        PlanResult result = new ProductionPlanner().plan(ironChain().build(),
                PlanRequest.of(Map.of(id("Plate"), Rate.perMinute(50)), Progression.of(), maxima("Ore", 1000))
                        .withCap(id("Ore"), Rate.perMinute(60)));

        assertThat(result).isInstanceOfSatisfying(Infeasible.class,
                i -> assertThat(i.reason()).isEqualTo(Infeasible.Reason.LP_INFEASIBLE));
    }

    @Test
    void names_the_items_without_source_that_an_unreachable_target_depends_on() {
        // S3-5. Réel : power slugs, biomasse, déchets nucléaires n'ont ni source libre ni recette.
        // Gadget ← Shard + Ore, Shard ← Slug, et Slug n'a aucune source.
        GameCatalog catalog = new Fixture().raw("Ore").solid("Slug", 1).solid("Shard", 1).solid("Gadget", 1)
                .solid("Plate", 1)
                .recipe("Recipe_Shard_C", 2, of("Slug", 1), of("Shard", 1))
                .recipe("Recipe_Gadget_C", 2, of("Shard", 1, "Ore", 1), of("Gadget", 1))
                .recipe("Recipe_Plate_C", 2, of("Ore", 1), of("Plate", 1))
                .build();

        PlanResult result = new ProductionPlanner().plan(catalog, PlanRequest.of(
                Map.of(id("Gadget"), Rate.perMinute(10), id("Plate"), Rate.perMinute(10)), Progression.of(),
                maxima("Ore", 1000)));

        assertThat(result).isInstanceOfSatisfying(Infeasible.class, i -> {
            assertThat(i.reason()).isEqualTo(Infeasible.Reason.UNREACHABLE);
            assertThat(i.unreachableTargets()).containsExactly(id("Gadget"));
            assertThat(i.missingSources()).containsExactly(id("Slug"));
            assertThat(i.message()).contains("Desc_Gadget_C", "Desc_Slug_C");
        });
    }

    @Test
    void says_when_a_target_only_lacks_a_recipe_of_the_progression() {
        // Revue de T1 : au palier 0, « Computer sans source » trompait ; sa recette existe, mais pas débloquée.
        GameCatalog catalog = new Fixture().raw("Ore").solid("Ingot", 2)
                .recipe("Recipe_Ingot_C", 2, of("Ore", 1), of("Ingot", 1), 1)
                .build();

        PlanResult result = new ProductionPlanner().plan(catalog,
                PlanRequest.of(Map.of(id("Ingot"), Rate.perMinute(30)), Progression.of(), maxima("Ore", 100)));

        assertThat(result).isInstanceOfSatisfying(Infeasible.class, i -> {
            assertThat(i.reason()).isEqualTo(Infeasible.Reason.UNREACHABLE);
            assertThat(i.message()).contains("Desc_Ingot_C", "not unlocked by the progression");
        });
    }

    @Test
    void the_reachability_diagnostic_alone_gives_the_same_answer_as_plan_without_solving() {
        // D-112 : les essais de recherches du MAM n'ont besoin que du diagnostic, sans LP.
        GameCatalog catalog = new Fixture().raw("Ore").solid("Ingot", 2)
                .recipe("Recipe_Ingot_C", 2, of("Ore", 1), of("Ingot", 1), 1)
                .build();
        ProductionPlanner planner = new ProductionPlanner();
        PlanRequest locked = PlanRequest.of(Map.of(id("Ingot"), Rate.perMinute(30)), Progression.of(),
                maxima("Ore", 100));
        PlanRequest unlocked = PlanRequest.of(Map.of(id("Ingot"), Rate.perMinute(30)),
                Progression.upToTier(catalog, 1), maxima("Ore", 100));

        assertThat(planner.unreachable(catalog, locked)).contains((Infeasible) planner.plan(catalog, locked));
        assertThat(planner.unreachable(catalog, unlocked)).isEmpty();
    }

    @Test
    void says_when_unreachable_targets_form_a_cycle_without_entry() {
        // A ← B et B ← A, sans autre recette : ni A ni B n'a de source, mais chacun a une recette.
        GameCatalog catalog = new Fixture().raw("Ore").solid("A", 1).solid("B", 1)
                .recipe("Recipe_A_C", 2, of("B", 1), of("A", 2))
                .recipe("Recipe_B_C", 2, of("A", 1), of("B", 2))
                .build();

        PlanResult result = new ProductionPlanner().plan(catalog,
                PlanRequest.of(Map.of(id("A"), Rate.perMinute(10)), Progression.of(), maxima("Ore", 100)));

        assertThat(result).isInstanceOfSatisfying(Infeasible.class, i -> {
            assertThat(i.missingSources()).isEmpty();
            assertThat(i.message()).contains("cycle");
        });
    }

    @Test
    void the_synthetic_water_recipe_is_a_column_without_ingredient_nor_resource_cost() {
        // Réel (D-09) : l'eau n'est pas une source libre, elle vient de Synthetic_WaterExtraction_C (120 m³/min par
        // extracteur). Concrete : 1 Ore + 2 Water → 1 Concrete en 2 s, soit Ore 30, Water 60 par minute.
        // 30 Concrete/min : 1 machine, 30 minerais, et 60/120 = 0,5 extracteur ; aucun maximum de carte pour l'eau.
        GameCatalog catalog = new Fixture().raw("Ore").syntheticWater().solid("Concrete", 1)
                .recipe("Recipe_Concrete_C", 2, of("Ore", 1, "Water", 2), of("Concrete", 1))
                .build();

        Plan plan = plan(catalog, PlanRequest.of(Map.of(id("Concrete"), Rate.perMinute(30)), Progression.of(),
                maxima("Ore", 1000)));

        assertThat(usage(plan, "Synthetic_WaterExtraction_C").machines()).isCloseTo(0.5, within(EPS));
        assertThat(plan.extraction()).containsOnlyKeys(id("Ore"));
        assertThat(plan.extraction().get(id("Ore")).perMinute()).isCloseTo(30, within(EPS));
    }

    @Test
    void uses_only_the_recipes_available_for_the_progression() {
        // Recipe_FromRare_C est la moins chère, mais elle n'est débloquée qu'au palier 1. Le maximum d'Ore (100)
        // est aussi son plafond par défaut : il couvre les 30 minerais/min nécessaires.
        GameCatalog catalog = twoIngotRecipes(1);
        Map<ItemId, Rate> target = Map.of(id("Ingot"), Rate.perMinute(30));
        Map<ItemId, Rate> maxima = maxima("Ore", 100, "Rare", 10_000);

        Plan start = plan(catalog, PlanRequest.of(target, Progression.of(), maxima));
        Plan tier1 = plan(catalog, PlanRequest.of(target, Progression.of(Fixture.tierSchematic(1)), maxima));

        assertThat(start.recipes()).extracting(u -> u.recipe().id().value()).containsExactly("Recipe_FromOre_C");
        assertThat(tier1.recipes()).extracting(u -> u.recipe().id().value()).containsExactly("Recipe_FromRare_C");
    }
}
