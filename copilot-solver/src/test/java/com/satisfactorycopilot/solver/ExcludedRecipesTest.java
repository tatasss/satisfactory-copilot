package com.satisfactorycopilot.solver;

import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.Progression;
import com.satisfactorycopilot.domain.Rate;
import com.satisfactorycopilot.domain.Recipe;
import com.satisfactorycopilot.domain.RecipeId;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.satisfactorycopilot.solver.Fixture.id;
import static com.satisfactorycopilot.solver.Fixture.of;
import static com.satisfactorycopilot.solver.ProductionPlannerTest.maxima;
import static com.satisfactorycopilot.solver.ProductionPlannerTest.plan;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

/**
 * Recettes exclues de la demande : un schematic débloque parfois plus que ce que l'appelant veut autoriser (API REST,
 * alternatives choisies une à une, D-17) ; l'appelant retire alors ces recettes de celles de la progression.
 */
class ExcludedRecipesTest {

    private static final RecipeId CHEAP = RecipeId.of("Recipe_PlateCheap_C");

    /** Deux recettes de plaques : la « bon marché » consomme deux fois moins de minerai. */
    private static GameCatalog twoPlateRecipes() {
        return new Fixture().raw("Ore").solid("Plate", 6)
                .recipe("Recipe_Plate_C", 6, of("Ore", 2), of("Plate", 1))
                .recipe("Recipe_PlateCheap_C", 6, of("Ore", 1), of("Plate", 1))
                .build();
    }

    private static PlanRequest request() {
        return PlanRequest.of(Map.of(id("Plate"), Rate.perMinute(10)), Progression.of(), maxima("Ore", 1000));
    }

    @Test
    void no_recipe_is_excluded_by_default() {
        assertThat(request().excludedRecipes()).isEmpty();
        assertThat(plan(twoPlateRecipes(), request()).recipes()).extracting(u -> u.recipe().id()).containsExactly(CHEAP);
    }

    @Test
    void available_recipes_are_those_of_the_progression_minus_the_excluded_ones_in_catalog_order() {
        GameCatalog catalog = twoPlateRecipes();

        assertThat(request().withoutRecipes(Set.of(CHEAP)).availableRecipes(catalog)).extracting(Recipe::id)
                .containsExactly(RecipeId.of("Recipe_Plate_C"));
        assertThat(request().availableRecipes(catalog)).isEqualTo(catalog.availableRecipes(Progression.of()));
    }

    @Test
    void the_solver_never_uses_an_excluded_recipe() {
        Plan plan = plan(twoPlateRecipes(), request().withoutRecipes(Set.of(CHEAP)));

        assertThat(plan.recipes()).extracting(u -> u.recipe().id()).containsExactly(RecipeId.of("Recipe_Plate_C"));
        assertThat(plan.extraction().get(id("Ore")).perMinute()).isEqualTo(20.0);
    }

    @Test
    void excluding_every_producer_makes_the_target_unreachable() {
        PlanResult result = new ProductionPlanner().plan(twoPlateRecipes(), request()
                .withoutRecipes(Set.of(CHEAP, RecipeId.of("Recipe_Plate_C"))));

        assertThat(result).isInstanceOfSatisfying(Infeasible.class,
                infeasible -> assertThat(infeasible.reason()).isEqualTo(Infeasible.Reason.UNREACHABLE));
    }

    @Test
    void the_exclusion_survives_the_other_builders_and_the_scale() {
        PlanRequest request = request().withoutRecipes(Set.of(CHEAP)).withCriteria(Criterion.MACHINES)
                .withMode(PlanMode.MAXIMISE).scaled(0.5);

        assertThat(request.excludedRecipes()).containsExactly(CHEAP);
    }

    @Test
    void the_verifier_rejects_a_plan_that_uses_an_excluded_recipe() {
        GameCatalog catalog = twoPlateRecipes();
        Plan plan = plan(catalog, request());

        assertThat(PlanVerifier.verify(catalog, request().withoutRecipes(Set.of(CHEAP)), plan))
                .anySatisfy(violation -> assertThat(violation).contains("Recipe_PlateCheap_C"));
    }

    @Test
    void an_unknown_excluded_recipe_is_a_caller_error() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new ProductionPlanner().plan(twoPlateRecipes(),
                        request().withoutRecipes(List.of(RecipeId.of("Recipe_Nope_C")))))
                .withMessageContaining("Recipe_Nope_C");
    }
}
