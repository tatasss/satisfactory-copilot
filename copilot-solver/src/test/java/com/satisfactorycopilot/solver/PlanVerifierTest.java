package com.satisfactorycopilot.solver;

import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.domain.Progression;
import com.satisfactorycopilot.domain.Rate;
import com.satisfactorycopilot.domain.Recipe;
import com.satisfactorycopilot.domain.RecipeId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Map;

import static com.satisfactorycopilot.solver.Fixture.id;
import static com.satisfactorycopilot.solver.Fixture.of;
import static org.assertj.core.api.Assertions.assertThat;

/** Vérificateur indépendant (D-16, R-01) : il recalcule chaque bilan à partir des seules recettes du catalogue. */
class PlanVerifierTest {

    /** Refine : 1 Ore → 1 Ingot + 1 Residue (fluide) ; Burn : 1 Residue + 1 Ore → 1 Junk ; Late, au palier 1. */
    static final GameCatalog CATALOG = new Fixture().raw("Ore").solid("Ingot", 2).fluid("Residue").solid("Junk", 1)
            .recipe("Recipe_Refine_C", 2, of("Ore", 1), of("Ingot", 1, "Residue", 1))
            .recipe("Recipe_Burn_C", 2, of("Residue", 1, "Ore", 1), of("Junk", 1))
            .recipe("Recipe_Late_C", 2, of("Ore", 1), of("Ingot", 1), 1)
            .build();

    static final PlanRequest REQUEST = PlanRequest.of(Map.of(id("Ingot"), Rate.perMinute(30)), Progression.of(),
            ProductionPlannerTest.maxima("Ore", 100));

    static Recipe recipe(String id) {
        return CATALOG.recipe(RecipeId.of(id)).orElseThrow();
    }

    /** Plan à la main : machines par recette et extraction de minerai ; surplus, totaux et graphe vides. */
    static Plan plan(double ore, Object... recipeAndMachines) {
        List<RecipeUsage> usages = new java.util.ArrayList<>();
        for (int i = 0; i < recipeAndMachines.length; i += 2) {
            double n = ((Number) recipeAndMachines[i + 1]).doubleValue();
            usages.add(new RecipeUsage(recipe((String) recipeAndMachines[i]), n, (int) Math.ceil(n), 100));
        }
        Map<ItemId, Rate> extraction = ore == 0 ? Map.of() : Map.of(id("Ore"), Rate.perMinute(ore));
        return new Plan(usages, REQUEST.targets(), extraction, Map.of(), 0, 0, 0, new FlowGraph(List.of(), List.of()), List.of(), 1, List.of());
    }

    static List<String> verify(Plan plan) {
        return PlanVerifier.verify(CATALOG, REQUEST, plan);
    }

    /** Plan correct du solveur : Refine × 1, Burn × 1, 60 minerais/min, 30 Junk/min en surplus. */
    static Plan solved() {
        return (Plan) new ProductionPlanner().plan(CATALOG, REQUEST);
    }

    static Plan with(Plan p, Map<ItemId, Surplus> surplus, double sinkPoints, double power, double machines) {
        return new Plan(p.recipes(), p.targets(), p.extraction(), surplus, sinkPoints, power, machines, p.graph(),
                p.objectives(), p.scale(), p.bottlenecks());
    }

    @Test
    void a_correct_plan_has_no_violation() {
        assertThat(verify(solved())).isEmpty();
    }

    @Test
    void checks_the_recipe_of_the_catalog_not_the_one_carried_by_the_plan() {
        // Refine falsifiée, sans minerai en entrée : avec elle, 30 minerais suffiraient en apparence.
        Recipe real = recipe("Recipe_Refine_C");
        Recipe forged = new Recipe(real.id(), real.name(), real.machine(), real.cycleSeconds(), List.of(),
                real.products(), real.alternate(), real.unlockedBy(), real.power(), real.synthetic());
        Plan plan = new Plan(List.of(new RecipeUsage(forged, 1, 1, 100), new RecipeUsage(recipe("Recipe_Burn_C"), 1, 1, 100)),
                REQUEST.targets(), Map.of(id("Ore"), Rate.perMinute(30)), Map.of(), 0, 0, 0, new FlowGraph(List.of(), List.of()), List.of(), 1, List.of());

        assertThat(verify(plan)).anyMatch(v -> v.contains("Recipe_Refine_C") && v.contains("catalog"));
    }

    @Test
    void a_non_finite_value_is_a_violation() {
        assertThat(verify(plan(60, "Recipe_Refine_C", Double.NaN, "Recipe_Burn_C", 1)))
                .anyMatch(v -> v.contains("Recipe_Refine_C") && v.contains("NaN"));
    }

    @Test
    void checks_the_targets_carried_by_the_plan() {
        Plan p = solved();
        Plan ghost = new Plan(p.recipes(), Map.of(id("Ghost"), Rate.perMinute(1)), p.extraction(), p.surplus(),
                p.sinkPointsPerMinute(), p.averagePowerMW(), p.machines(), p.graph(), p.objectives(), p.scale(), p.bottlenecks());

        assertThat(verify(ghost)).anyMatch(v -> v.contains("Desc_Ghost_C"))
                .anyMatch(v -> v.contains("targets") && v.contains("request"));
    }

    @Test
    void checks_the_reported_surplus_and_sink_points() {
        Plan p = solved();
        Surplus junk = p.surplus().get(id("Junk"));

        // Surplus de Junk omis ; surplus annoncé sur un item interdit ; points du Sink faux.
        assertThat(verify(with(p, Map.of(), 0, p.averagePowerMW(), p.machines())))
                .anyMatch(v -> v.contains("Desc_Junk_C") && v.contains("surplus"));
        assertThat(verify(with(p, Map.of(id("Junk"), junk, id("Residue"),
                        new Surplus(id("Residue"), Rate.perMinute(1), 0)), junk.sinkPointsPerMinute(), p.averagePowerMW(), p.machines())))
                .anyMatch(v -> v.contains("Desc_Residue_C") && v.contains("surplus"));
        assertThat(verify(with(p, Map.of(id("Junk"), new Surplus(id("Junk"), junk.rate(), 999)), 999,
                p.averagePowerMW(), p.machines())))
                .anyMatch(v -> v.contains("Desc_Junk_C") && v.contains("sink points"));
    }

    @Test
    void checks_the_reported_totals() {
        Plan p = solved();

        assertThat(verify(with(p, p.surplus(), p.sinkPointsPerMinute(), p.averagePowerMW() + 1, p.machines())))
                .anyMatch(v -> v.contains("power"));
        assertThat(verify(with(p, p.surplus(), p.sinkPointsPerMinute(), p.averagePowerMW(), p.machines() + 1)))
                .anyMatch(v -> v.contains("machines"));
        RecipeUsage refine = p.recipes().get(0);
        Plan badRounding = new Plan(List.of(new RecipeUsage(refine.recipe(), refine.machines(), 0, 100), p.recipes().get(1)),
                p.targets(), p.extraction(), p.surplus(), p.sinkPointsPerMinute(), p.averagePowerMW(), p.machines(), p.graph(), p.objectives(),
                p.scale(), p.bottlenecks());
        assertThat(verify(badRounding)).anyMatch(v -> v.contains("Recipe_Refine_C") && v.contains("rounded"));
    }

    @Test
    void checks_the_flow_graph() {
        Plan p = solved();
        Plan noGraph = new Plan(p.recipes(), p.targets(), p.extraction(), p.surplus(), p.sinkPointsPerMinute(),
                p.averagePowerMW(), p.machines(), new FlowGraph(List.of(), List.of()), List.of(), 1, List.of());

        assertThat(verify(noGraph)).anyMatch(v -> v.contains("graph"));
    }

    @Test
    void detects_an_unmet_target() {
        assertThat(verify(plan(30, "Recipe_Refine_C", 0.5, "Recipe_Burn_C", 0.5)))
                .anyMatch(v -> v.contains("Desc_Ingot_C") && v.contains("target"));
    }

    @Test
    void detects_an_exceeded_cap() {
        // 120 minerais extraits pour un plafond (maximum de la carte) de 100 ; 60 restent en trop.
        assertThat(verify(plan(120, "Recipe_Refine_C", 1, "Recipe_Burn_C", 1)))
                .anyMatch(v -> v.contains("Desc_Ore_C") && v.contains("cap"));
    }

    @Test
    void detects_a_forbidden_surplus() {
        // Sans Burn, les 30 résidus/min (fluide non sinkable) restent sur les bras.
        assertThat(verify(plan(30, "Recipe_Refine_C", 1)))
                .anyMatch(v -> v.contains("Desc_Residue_C") && v.contains("surplus"));
    }

    @Test
    void detects_a_surplus_of_a_free_source() {
        assertThat(verify(plan(90, "Recipe_Refine_C", 1, "Recipe_Burn_C", 1)))
                .anyMatch(v -> v.contains("Desc_Ore_C") && v.contains("surplus"));
    }

    @Test
    void detects_an_unavailable_recipe() {
        assertThat(verify(plan(60, "Recipe_Refine_C", 1, "Recipe_Burn_C", 1, "Recipe_Late_C", 0.001)))
                .anyMatch(v -> v.contains("Recipe_Late_C") && v.contains("not available"));
    }

    @Test
    void detects_a_negative_variable() {
        assertThat(verify(plan(-30, "Recipe_Refine_C", 1, "Recipe_Burn_C", -1)))
                .anyMatch(v -> v.contains("Recipe_Burn_C") && v.contains("negative"))
                .anyMatch(v -> v.contains("Desc_Ore_C") && v.contains("negative"));
    }

    @Test
    void checks_the_reported_objectives() {
        Plan p = solved();
        Objective resources = p.objectives().get(0);

        // Valeur fausse ; niveau manquant ; niveau en trop.
        assertThat(verify(withObjectives(p, List.of(new Objective(resources.level(), resources.value() + 1)))))
                .anyMatch(v -> v.contains("WEIGHTED_RESOURCES"));
        assertThat(verify(withObjectives(p, List.of()))).anyMatch(v -> v.contains("objective levels"));
        PlanRequest penalized = REQUEST.withSurplus(id("Junk"), SurplusPolicy.PENALIZED);
        Plan withPenalty = (Plan) new ProductionPlanner().plan(CATALOG, penalized);
        Objective penalty = withPenalty.objectives().get(1);
        assertThat(PlanVerifier.verify(CATALOG, penalized, withObjectives(withPenalty,
                List.of(withPenalty.objectives().get(0), new Objective(penalty.level(), penalty.value() + 1)))))
                .anyMatch(v -> v.contains("SURPLUS_PENALTY"));
        assertThat(verify(withObjectives(p, List.of(resources, new Objective(Criterion.POWER, p.averagePowerMW())))))
                .anyMatch(v -> v.contains("objective levels"));
    }

    static Plan withObjectives(Plan p, List<Objective> objectives) {
        return new Plan(p.recipes(), p.targets(), p.extraction(), p.surplus(), p.sinkPointsPerMinute(),
                p.averagePowerMW(), p.machines(), p.graph(), objectives, p.scale(), p.bottlenecks());
    }

    // --- T3 : échelle et goulots ---

    static Plan withScale(Plan p, Map<ItemId, Rate> targets, double scale, List<Bottleneck> bottlenecks) {
        return new Plan(p.recipes(), targets, p.extraction(), p.surplus(), p.sinkPointsPerMinute(), p.averagePowerMW(),
                p.machines(), p.graph(), p.objectives(), scale, bottlenecks);
    }

    @Test
    void rejects_targets_that_are_not_the_scale_times_the_request() {
        // L'échelle annoncée ne correspond pas aux cibles portées (ni aux bilans) : rejeté.
        Plan p = solved();

        assertThat(verify(withScale(p, p.targets(), 0.5, List.of()))).anyMatch(v -> v.contains("scale"));
    }

    @ParameterizedTest
    @ValueSource(doubles = {0, -1, 1.5, Double.NaN, Double.POSITIVE_INFINITY})
    void rejects_a_scale_out_of_range_in_fixed_mode(double scale) {
        // Mode fixe : 0 < λ ≤ 1 (λ < 1 pour un plan partiel, D-13). Cibles cohérentes avec λ quand il est fini : seule
        // la plage est en faute.
        Plan p = solved();
        Map<ItemId, Rate> targets = Double.isFinite(scale) ? Map.of(id("Ingot"), Rate.perMinute(30 * scale)) : p.targets();

        assertThat(verify(withScale(p, targets, scale, List.of()))).anyMatch(v -> v.contains("out of range"));
    }

    @Test
    void accepts_a_scale_above_one_in_maximise_mode() {
        // Mode maximiser : λ > 1 est le cas normal. Le plan à la main fait 30 lingots/min pour une proportion de 20 :
        // λ = 1,5, cibles et bilans cohérents.
        PlanRequest maximise = PlanRequest.of(Map.of(id("Ingot"), Rate.perMinute(20)), Progression.of(),
                REQUEST.mapMaxima()).withMode(PlanMode.MAXIMISE);
        Plan p = solved();

        assertThat(PlanVerifier.verify(CATALOG, maximise, withScale(p, p.targets(), 1.5, List.of()))).isEmpty();
    }

    @Test
    void rejects_a_bottleneck_that_contradicts_the_request() {
        // Un plafond sur un item qui n'est pas une source libre ; un bilan strict sur un item dont le surplus est permis ;
        // un goulot en double.
        Plan p = solved();
        Bottleneck capOnJunk = new Bottleneck(Bottleneck.Kind.CAP, id("Junk"));
        Bottleneck forbiddenOnJunk = new Bottleneck(Bottleneck.Kind.FORBIDDEN_SURPLUS, id("Junk"));
        Bottleneck ore = new Bottleneck(Bottleneck.Kind.CAP, id("Ore"));

        assertThat(verify(withScale(p, p.targets(), 1, List.of(capOnJunk)))).anyMatch(v -> v.contains("bottleneck"));
        assertThat(verify(withScale(p, p.targets(), 1, List.of(forbiddenOnJunk)))).anyMatch(v -> v.contains("bottleneck"));
        assertThat(verify(withScale(p, p.targets(), 1, List.of(ore, ore)))).anyMatch(v -> v.contains("bottleneck"));
    }
}
