package com.satisfactorycopilot.application.planning;

import com.satisfactorycopilot.application.catalog.CatalogSource;
import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.domain.Progression;
import com.satisfactorycopilot.domain.Rate;
import com.satisfactorycopilot.domain.Recipe;
import com.satisfactorycopilot.domain.RecipeId;
import com.satisfactorycopilot.domain.SchematicId;
import com.satisfactorycopilot.solver.PlanMode;
import com.satisfactorycopilot.solver.PlanRequest;
import com.satisfactorycopilot.solver.PlanResult;
import com.satisfactorycopilot.solver.ProductionPlanner;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Calcul d'un plan, partagé par les adaptateurs entrants (D-58, D-64) : valide la {@link PlanQuery}, la traduit en
 * {@link PlanRequest} et renvoie le {@link PlanResult} du solveur tel quel. Chaque adaptateur fait sa propre
 * traduction du résultat.
 */
public class PlanningUseCase {

    private final CatalogSource catalogSource;
    private final ProductionPlanner planner;

    public PlanningUseCase(CatalogSource catalogSource, ProductionPlanner planner) {
        this.catalogSource = catalogSource;
        this.planner = planner;
    }

    /**
     * Calcule le plan demandé.
     *
     * @throws InvalidPlanQueryException si la demande enfreint une règle de D-17
     */
    public PlanResult plan(PlanQuery query) {
        GameCatalog catalog = catalogSource.catalog();
        PlanQueryValidator.validate(query, catalog);
        return planner.plan(catalog, toPlanRequest(query));
    }

    /** Demande du solveur, sans validation : la demande est supposée valide (exposée pour les tests des adaptateurs). */
    public PlanRequest toPlanRequest(PlanQuery query) {
        GameCatalog catalog = catalogSource.catalog();
        Map<ItemId, Rate> targets = new LinkedHashMap<>();
        for (PlanQuery.Target target : query.targets()) {
            targets.put(ItemId.of(target.itemId()), Rate.perMinute(target.ratePerMinute()));
        }
        int tier = Objects.requireNonNullElse(query.tier(), PlanQuery.DEFAULT_TIER);
        Set<SchematicId> base = new HashSet<>(Progression.upToTier(catalog, tier).unlocked());
        // Les recherches du MAM cochées s'ajoutent au palier, toutes leurs recettes comprises (D-94, D-97).
        for (String research : Objects.requireNonNullElse(query.mamResearchIds(), List.<String>of())) {
            base.add(SchematicId.of(research));
        }
        Progression byTier = new Progression(base);
        // Recettes autorisées : celles du palier et des recherches, plus exactement les alternatives cochées (D-17,
        // « une à une »).
        Set<RecipeId> allowed = catalog.availableRecipes(byTier).stream().map(Recipe::id)
                .collect(Collectors.toCollection(HashSet::new));
        Set<SchematicId> unlocked = new HashSet<>(byTier.unlocked());
        for (String alternate : Objects.requireNonNullElse(query.alternateRecipeIds(), List.<String>of())) {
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
        PlanRequest request = PlanRequest.of(targets, progression, catalogSource.mapMaxima()).withoutRecipes(excluded);
        if (query.mode() != null) {
            request = request.withMode(PlanMode.valueOf(query.mode()));
        }
        for (PlanQuery.Limit limit : Objects.requireNonNullElse(query.resourceLimits(), List.<PlanQuery.Limit>of())) {
            request = request.withCap(ItemId.of(limit.itemId()), Rate.perMinute(limit.ratePerMinute()));
        }
        return request;
    }
}
