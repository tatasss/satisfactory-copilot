package com.satisfactorycopilot.app.planning;

import com.satisfactorycopilot.app.api.dto.PlanRequestDto;
import com.satisfactorycopilot.app.api.dto.PlanResponse;
import com.satisfactorycopilot.app.api.dto.TargetDto;
import com.satisfactorycopilot.app.catalog.CatalogSource;
import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.domain.Progression;
import com.satisfactorycopilot.domain.Rate;
import com.satisfactorycopilot.domain.Recipe;
import com.satisfactorycopilot.domain.RecipeId;
import com.satisfactorycopilot.domain.SchematicId;
import com.satisfactorycopilot.solver.Infeasible;
import com.satisfactorycopilot.solver.Plan;
import com.satisfactorycopilot.solver.PlanRequest;
import com.satisfactorycopilot.solver.PlanResult;
import com.satisfactorycopilot.solver.ProductionPlanner;
import com.satisfactorycopilot.solver.Unbounded;
import org.springframework.stereotype.Service;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/** Traduit une demande HTTP en {@link PlanRequest}, appelle le solveur et traduit son résultat (D-26). */
@Service
public class PlanningService {

    private final CatalogSource catalogSource;
    private final ProductionPlanner planner;

    public PlanningService(CatalogSource catalogSource, ProductionPlanner planner) {
        this.catalogSource = catalogSource;
        this.planner = planner;
    }

    /**
     * Calcule le plan demandé.
     *
     * @throws InvalidPlanRequestException si la requête enfreint une règle de D-17
     * @throws InfeasiblePlanException    si les objectifs ne sont pas atteignables
     */
    public PlanResponse plan(PlanRequestDto dto) {
        GameCatalog catalog = catalogSource.catalog();
        PlanRequestValidator.validate(dto, catalog);
        PlanResult result = planner.plan(catalog, toPlanRequest(dto));
        return switch (result) {
            case Plan plan -> PlanMapper.toResponse(catalog, plan);
            case Infeasible infeasible -> throw new InfeasiblePlanException(
                    PlanMapper.toInfeasible(catalog, infeasible), infeasible.message());
            // Impossible en mode fixe : une anomalie du solveur, jamais une réponse métier (D-22).
            case Unbounded unbounded -> throw new IllegalStateException("unbounded plan in fixed mode: " + unbounded);
        };
    }

    /** Demande du solveur : la requête est supposée valide (validée en amont par l'API). */
    PlanRequest toPlanRequest(PlanRequestDto dto) {
        GameCatalog catalog = catalogSource.catalog();
        Map<ItemId, Rate> targets = new LinkedHashMap<>();
        for (TargetDto target : dto.targets()) {
            targets.put(ItemId.of(target.itemId()), Rate.perMinute(target.ratePerMinute()));
        }
        int tier = Objects.requireNonNullElse(dto.tier(), PlanRequestDto.DEFAULT_TIER);
        Progression byTier = Progression.upToTier(catalog, tier);
        // Recettes autorisées : celles du palier, plus exactement les alternatives cochées (D-17, « une à une »).
        Set<RecipeId> allowed = catalog.availableRecipes(byTier).stream().map(Recipe::id)
                .collect(Collectors.toCollection(HashSet::new));
        Set<SchematicId> unlocked = new HashSet<>(byTier.unlocked());
        for (String alternate : Objects.requireNonNullElse(dto.alternateRecipeIds(), List.<String>of())) {
            Recipe recipe = catalog.recipe(RecipeId.of(alternate)).orElseThrow();
            allowed.add(recipe.id());
            unlocked.addAll(recipe.unlockedBy());
        }
        // Les schematics d'une alternative en débloquent souvent d'autres (schematic CUSTOM du charbon de bois →
        // biocharbon, disque dur à deux recettes) : retirées, sinon le plan utiliserait une recette non cochée.
        Progression progression = new Progression(unlocked);
        Set<RecipeId> excluded = catalog.availableRecipes(progression).stream().map(Recipe::id)
                .filter(id -> !allowed.contains(id))
                .collect(Collectors.toSet());
        return PlanRequest.of(targets, progression, catalogSource.mapMaxima()).withoutRecipes(excluded);
    }
}
