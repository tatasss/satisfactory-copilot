package com.satisfactorycopilot.app.planning;

import com.satisfactorycopilot.app.api.dto.PlanRequestDto;
import com.satisfactorycopilot.app.api.dto.TargetDto;
import com.satisfactorycopilot.application.catalog.CatalogSource;
import com.satisfactorycopilot.app.catalog.GameDataProperties;
import com.satisfactorycopilot.app.catalog.StartupCatalogSource;
import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.Progression;
import com.satisfactorycopilot.domain.Recipe;
import com.satisfactorycopilot.domain.RecipeId;
import com.satisfactorycopilot.solver.ProductionPlanner;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Sur les vraies données, une alternative choisie ne débloque qu'elle-même (D-17 « une à une ») : ses schematics
 * débloquent souvent d'autres recettes (schematic CUSTOM de Charbon de bois → Biocharbon, disque dur à deux recettes),
 * que l'API retire (revue Opus).
 */
@EnabledIfEnvironmentVariable(named = "SATISFACTORY_DOCS_DIR", matches = ".+")
class RealGameAlternatesTest {

    private final CatalogSource source =
            new StartupCatalogSource(new GameDataProperties(System.getenv("SATISFACTORY_DOCS_DIR"), "fr"));
    private final GameCatalog catalog = source.catalog();
    private final PlanningService service = new PlanningService(source, new ProductionPlanner());

    private Set<RecipeId> addedBy(List<String> alternates) {
        Set<RecipeId> tier9 = ids(catalog.availableRecipes(Progression.upToTier(catalog, 9)));
        Set<RecipeId> available = ids(service.toPlanRequest(new PlanRequestDto(
                List.of(new TargetDto("Desc_Computer_C", 5.0)), alternates, null)).availableRecipes(catalog));
        Set<RecipeId> added = new HashSet<>(available);
        added.removeAll(tier9);
        return added;
    }

    private static Set<RecipeId> ids(List<Recipe> recipes) {
        return recipes.stream().map(Recipe::id).collect(Collectors.toSet());
    }

    @Test
    void charcoal_alone_does_not_unlock_biocoal() {
        assertThat(addedBy(List.of("Recipe_Alternate_Coal_1_C")))
                .containsExactly(RecipeId.of("Recipe_Alternate_Coal_1_C"));
    }

    @Test
    void every_alternate_adds_exactly_itself_to_the_tier_nine_recipes() {
        Set<RecipeId> tier9 = ids(catalog.availableRecipes(Progression.upToTier(catalog, 9)));
        for (Recipe alternate : catalog.recipes()) {
            if (alternate.alternate()) {
                Set<RecipeId> expected = tier9.contains(alternate.id()) ? Set.of() : Set.of(alternate.id());
                assertThat(addedBy(List.of(alternate.id().value()))).as(alternate.id().value())
                        .isEqualTo(expected);
            }
        }
    }

    @Test
    void all_alternates_together_add_exactly_the_alternates() {
        List<String> all = catalog.recipes().stream().filter(Recipe::alternate).map(r -> r.id().value()).toList();
        Set<RecipeId> tier9 = ids(catalog.availableRecipes(Progression.upToTier(catalog, 9)));
        Set<RecipeId> expected = catalog.recipes().stream().filter(Recipe::alternate).map(Recipe::id)
                .filter(id -> !tier9.contains(id)).collect(Collectors.toSet());

        assertThat(addedBy(all)).isEqualTo(expected);
    }
}
