package com.satisfactorycopilot.application.planning;

import com.satisfactorycopilot.application.FixtureCatalog;
import com.satisfactorycopilot.application.catalog.CatalogSource;
import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.domain.Rate;
import com.satisfactorycopilot.domain.Recipe;
import com.satisfactorycopilot.domain.RecipeId;
import com.satisfactorycopilot.domain.Schematic;
import com.satisfactorycopilot.domain.SchematicId;
import com.satisfactorycopilot.domain.SchematicType;
import com.satisfactorycopilot.solver.Bottleneck;
import com.satisfactorycopilot.solver.Criterion;
import com.satisfactorycopilot.solver.Infeasible;
import com.satisfactorycopilot.solver.Plan;
import com.satisfactorycopilot.solver.PlanMode;
import com.satisfactorycopilot.solver.PlanRequest;
import com.satisfactorycopilot.solver.PlanResult;
import com.satisfactorycopilot.solver.ProductionPlanner;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

class PlanningUseCaseTest {

    private static final RecipeId ALTERNATE_PLASTIC = RecipeId.of("Recipe_Alternate_Plastic_1_C");
    private static final RecipeId PLASTIC = RecipeId.of("Recipe_Plastic_C");
    private static final ItemId OIL = ItemId.of("Desc_LiquidOil_C");
    private static final List<PlanQuery.Target> TARGET = List.of(new PlanQuery.Target("Desc_HeavyOilResidue_C", 20.0));

    private final CatalogSource source = FixtureCatalog.catalogSource();
    private final GameCatalog catalog = source.catalog();
    private final PlanningUseCase service = new PlanningUseCase(source, new ProductionPlanner());

    private static PlanQuery request(List<String> alternates, Integer tier) {
        return new PlanQuery(List.of(new PlanQuery.Target("Desc_HeavyOilResidue_C", 20.0)), alternates, tier);
    }

    private List<RecipeId> available(PlanRequest request) {
        return request.availableRecipes(catalog).stream().map(Recipe::id).toList();
    }

    @Test
    void builds_a_fixed_request_with_the_solver_defaults_and_the_map_maxima() {
        PlanRequest request = service.toPlanRequest(request(null, null));

        assertThat(request.targets()).containsExactly(Map.entry(ItemId.of("Desc_HeavyOilResidue_C"), Rate.perMinute(20)));
        assertThat(request.mode()).isEqualTo(PlanMode.FIXED);
        assertThat(request.criteria()).containsExactly(Criterion.WEIGHTED_RESOURCES);
        assertThat(request.caps()).isEmpty();
        assertThat(request.surplus()).isEmpty();
        assertThat(request.mapMaxima()).isEqualTo(source.mapMaxima());
    }

    @Test
    void default_tier_is_nine_and_alternates_are_not_unlocked_by_it() {
        PlanRequest request = service.toPlanRequest(request(null, null));

        assertThat(available(request)).contains(PLASTIC).doesNotContain(ALTERNATE_PLASTIC);
    }

    @Test
    void a_chosen_alternate_is_made_available_to_the_solver_through_its_schematics() {
        PlanRequest request = service.toPlanRequest(request(List.of(ALTERNATE_PLASTIC.value()), null));

        assertThat(available(request)).contains(PLASTIC, ALTERNATE_PLASTIC);
    }

    @Test
    void the_tier_limits_the_milestones() {
        // Recipe_Plastic_C est débloquée par le milestone 5-1 : absente au palier 4.
        assertThat(available(service.toPlanRequest(request(List.of(), 4)))).doesNotContain(PLASTIC);
        assertThat(available(service.toPlanRequest(request(List.of(), 5)))).contains(PLASTIC);
    }

    @Test
    void mode_defaults_to_fixed_and_limits_to_none() {
        PlanRequest request = service.toPlanRequest(request(null, null));

        assertThat(request.mode()).isEqualTo(PlanMode.FIXED);
        assertThat(request.caps()).isEmpty();
    }

    @Test
    void the_mode_and_the_limits_reach_the_solver() {
        PlanRequest request = service.toPlanRequest(new PlanQuery(TARGET, null, null, "MAXIMISE",
                List.of(new PlanQuery.Limit(OIL.value(), 300.0))));

        assertThat(request.mode()).isEqualTo(PlanMode.MAXIMISE);
        assertThat(request.caps()).containsExactly(Map.entry(OIL, Rate.perMinute(300)));
        assertThat(request.mapMaxima()).isEqualTo(source.mapMaxima());
    }

    @Test
    void maximising_under_a_limit_scales_the_proportions_up_to_the_bottleneck() {
        PlanResult result = service.plan(new PlanQuery(TARGET, null, null, "MAXIMISE",
                List.of(new PlanQuery.Limit(OIL.value(), 300.0))));

        Plan plan = (Plan) result;
        assertThat(plan.scale()).isGreaterThan(1);
        // Le solveur se tient juste sous l'optimum : λ_eff = λ* × (1 − 1e-6).
        assertThat(plan.extraction().get(OIL).perMinute()).isCloseTo(300, within(1e-3));
        assertThat(plan.bottlenecks()).extracting(Bottleneck::item).contains(OIL);
    }

    @Test
    void a_fixed_target_beyond_a_limit_gives_a_partial_plan_and_its_bottleneck() {
        PlanResult result = service.plan(new PlanQuery(TARGET, null, null, null,
                List.of(new PlanQuery.Limit(OIL.value(), 1.0))));

        Infeasible infeasible = (Infeasible) result;
        assertThat(infeasible.lambda()).isBetween(0.0, 1.0).isGreaterThan(0);
        assertThat(infeasible.partial()).isPresent();
        assertThat(infeasible.bottlenecks()).extracting(Bottleneck::item).contains(OIL);
    }

    @Test
    void a_zero_limit_leaves_nothing_to_produce() {
        PlanResult result = service.plan(new PlanQuery(TARGET, null, null, null,
                List.of(new PlanQuery.Limit(OIL.value(), 0.0))));

        assertThat(((Infeasible) result).lambda()).isZero();
    }

    private static final RecipeId FUEL = RecipeId.of("Recipe_LiquidFuel_C");
    private static final RecipeId RESIDUAL_FUEL = RecipeId.of("Recipe_Alternate_ResidualFuel_C");
    private static final List<PlanQuery.Target> FUEL_TARGET = List.of(new PlanQuery.Target("Desc_LiquidFuel_C", 10.0));

    private static PlanQuery fuel(List<String> alternates, List<String> research) {
        return new PlanQuery(FUEL_TARGET, alternates, null, null, null, research);
    }

    @Test
    void without_mam_research_its_recipes_stay_locked() {
        PlanResult result = service.plan(fuel(null, null));

        assertThat(result).isInstanceOf(Infeasible.class);
        assertThat(((Infeasible) result).reason()).isEqualTo(Infeasible.Reason.UNREACHABLE);
        assertThat(available(service.toPlanRequest(fuel(null, null)))).doesNotContain(FUEL, RESIDUAL_FUEL);
    }

    @Test
    void a_checked_mam_research_makes_its_recipes_available() {
        PlanResult result = service.plan(fuel(null, List.of("Research_Sulfur_LiquidFuel_C")));

        assertThat(result).isInstanceOf(Plan.class);
        assertThat(available(service.toPlanRequest(fuel(null, List.of("Research_Sulfur_LiquidFuel_C")))))
                .contains(FUEL).doesNotContain(RESIDUAL_FUEL);
    }

    @Test
    void a_mam_recipe_named_alternate_is_usable_without_being_checked_as_an_alternate() {
        Plan plan = (Plan) service.plan(fuel(null, List.of("Research_Mycelia_ResidualFuel_C")));

        assertThat(plan.recipes()).extracting(u -> u.recipe().id()).contains(RESIDUAL_FUEL);
    }

    @Test
    void a_research_makes_the_alternates_of_the_schematics_it_grants_available_without_checking_them() {
        PlanRequest request = service.toPlanRequest(fuel(null, List.of("Research_Mycelia_ResidualFuel_C")));

        assertThat(available(request)).contains(RESIDUAL_FUEL, ALTERNATE_PLASTIC);
    }

    @Test
    void checking_an_alternate_does_not_exclude_the_recipes_of_checked_mam_research() {
        PlanRequest request = service.toPlanRequest(fuel(List.of(ALTERNATE_PLASTIC.value()),
                List.of("Research_Sulfur_LiquidFuel_C")));

        assertThat(available(request)).contains(FUEL, ALTERNATE_PLASTIC, PLASTIC);
    }

    @Test
    void mam_research_adds_to_the_tier_and_does_not_unlock_its_milestones() {
        // Au palier 4, le plastique (milestone 5-1) reste verrouillé même avec une recherche du MAM.
        PlanRequest request = service.toPlanRequest(new PlanQuery(FUEL_TARGET, null, 4, null, null,
                List.of("Research_Sulfur_LiquidFuel_C")));

        assertThat(available(request)).contains(FUEL).doesNotContain(PLASTIC);
    }

    @Test
    void names_the_mam_research_that_would_unlock_an_unreachable_target() {
        PlanQuery query = fuel(null, null);
        Infeasible infeasible = (Infeasible) service.plan(query);

        PlanningUseCase.Explanation explanation = service.explain(query, infeasible);

        // Deux recherches débloquent le carburant : la première dans l'ordre d'affichage (Soufre avant Mycélium) reste,
        // l'autre, superflue une fois la première cochée, n'est pas citée (D-112).
        assertThat(explanation.missingResearch()).extracting(s -> s.id().value())
                .containsExactly("Research_Sulfur_LiquidFuel_C");
        assertThat(explanation.text()).isEqualTo("Objectif inatteignable : il manque une recherche du MAM pour produire"
                + " Carburant. Coche la recherche du MAM « Carburant liquide » pour débloquer l'objectif.");
    }

    @Test
    void suggests_no_research_when_the_target_is_reachable_once_checked() {
        assertThat(service.plan(fuel(null, List.of("Research_Sulfur_LiquidFuel_C")))).isNotInstanceOf(Infeasible.class);
    }

    @Test
    void suggests_no_research_when_no_research_would_unlock_the_target() {
        PlanQuery query = new PlanQuery(List.of(new PlanQuery.Target("Desc_Plastic_C", 10.0)), null, 0);
        Infeasible infeasible = (Infeasible) service.plan(query);

        PlanningUseCase.Explanation explanation = service.explain(query, infeasible);

        assertThat(explanation.missingResearch()).isEmpty();
        assertThat(explanation.text()).isEqualTo(InfeasibleExplanation.of(catalog, infeasible)).doesNotContain("Coche");
    }

    @Test
    void discontinued_research_are_removed_first_and_current_ones_keep_their_display_order() {
        Schematic current1 = research("Fusil");
        Schematic discontinued = research("Discontinued - Rifle Cartridges");
        Schematic current2 = research("Poudre noire");

        assertThat(PlanningUseCase.removalOrder(List.of(discontinued, current1, current2)))
                .containsExactly(current1, current2, discontinued);
    }

    private static Schematic research(String name) {
        return new Schematic(SchematicId.of("Research_" + name.hashCode() + "_C"), name, SchematicType.MAM, 0, Set.of(),
                Set.of(), false, false);
    }

    @Test
    void lists_several_missing_research_in_one_sentence() {
        assertThat(InfeasibleExplanation.researchSentence(List.of("A", "B", "C")))
                .isEqualTo(" Coche les recherches du MAM « A », « B » et « C » pour débloquer l'objectif.");
        assertThat(InfeasibleExplanation.researchSentence(List.of("A", "B")))
                .isEqualTo(" Coche les recherches du MAM « A » et « B » pour débloquer l'objectif.");
        assertThat(InfeasibleExplanation.researchSentence(List.of())).isEmpty();
    }

    @Test
    void an_invalid_query_never_reaches_the_solver() {
        assertThatThrownBy(() -> service.plan(new PlanQuery(TARGET, null, null, "MAXIMUM", null)))
                .isInstanceOf(InvalidPlanQueryException.class);
    }
}
