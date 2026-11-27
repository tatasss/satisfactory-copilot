package com.satisfactorycopilot.app.planning;

import com.satisfactorycopilot.app.FixtureDocs;
import com.satisfactorycopilot.app.api.dto.PlanRequestDto;
import com.satisfactorycopilot.app.api.dto.TargetDto;
import com.satisfactorycopilot.app.catalog.CatalogSource;
import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.domain.Rate;
import com.satisfactorycopilot.domain.Recipe;
import com.satisfactorycopilot.domain.RecipeId;
import com.satisfactorycopilot.solver.Criterion;
import com.satisfactorycopilot.solver.PlanMode;
import com.satisfactorycopilot.solver.PlanRequest;
import com.satisfactorycopilot.solver.ProductionPlanner;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class PlanningServiceTest {

    private static final RecipeId ALTERNATE_PLASTIC = RecipeId.of("Recipe_Alternate_Plastic_1_C");
    private static final RecipeId PLASTIC = RecipeId.of("Recipe_Plastic_C");

    private final CatalogSource source = FixtureDocs.catalogSource();
    private final GameCatalog catalog = source.catalog();
    private final PlanningService service = new PlanningService(source, new ProductionPlanner());

    private static PlanRequestDto request(List<String> alternates, Integer tier) {
        return new PlanRequestDto(List.of(new TargetDto("Desc_HeavyOilResidue_C", 20.0)), alternates, tier);
    }

    private List<RecipeId> available(PlanRequest request) {
        return catalog.availableRecipes(request.progression()).stream().map(Recipe::id).toList();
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
}
