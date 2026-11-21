package com.satisfactorycopilot.solver;

import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.Item;
import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.domain.Rate;
import com.satisfactorycopilot.domain.Recipe;
import org.ojalgo.optimisation.Optimisation;
import org.ojalgo.optimisation.Variable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Planificateur (D-01, étape 3 T1) : valide la demande, lance le diagnostic d'atteignabilité (S3-5), résout le
 * {@link LpModel} en minimisant les ressources pondérées (S3-2), puis fait vérifier chaque plan (D-16).
 * <p>
 * Tout suit l'ordre du catalogue ({@link GameCatalog#availableRecipes}, {@link GameCatalog#items()}), jamais celui
 * d'un {@code Set} (R-03).
 */
public final class ProductionPlanner {

    /** En deçà, un débit ou un nombre de machines issu du LP est considéré comme nul. */
    static final double ZERO = 1e-9;

    public PlanResult plan(GameCatalog catalog, PlanRequest request) {
        List<Recipe> recipes = catalog.availableRecipes(request.progression());
        List<Item> sources = catalog.freeSources();
        Set<ItemId> free = sources.stream().map(Item::id).collect(Collectors.toSet());
        validate(catalog, request, free);
        Optional<Infeasible> unreachable = Reachability.check(catalog, recipes, free, request.targets());
        if (unreachable.isPresent()) {
            return unreachable.get();
        }

        LpModel lp = new LpModel(catalog, request, recipes, sources, free);
        Optimisation.Result result = lp.minimise(lp.weightedResources);
        if (result.getState() == Optimisation.State.INFEASIBLE) {
            return new Infeasible(Infeasible.Reason.LP_INFEASIBLE, List.of(), List.of(),
                    "no plan satisfies the targets within the caps and surplus policies");
        }
        if (!result.getState().isOptimal()) {
            // Échec numérique ou état inattendu du solveur : un bug à signaler, pas une infaisabilité (non borné : T3).
            throw new IllegalStateException("LP solver ended in state " + result.getState());
        }
        Plan plan = toPlan(catalog, request, lp, result);
        List<String> violations = PlanVerifier.verify(catalog, request, plan);
        if (!violations.isEmpty()) {
            // D-16 : un plan qui ne passe pas le vérificateur est un bug du solveur, jamais un résultat.
            throw new IllegalStateException("solver produced an invalid plan: " + violations);
        }
        return plan;
    }

    /** Demande cohérente avec le catalogue ; sinon IllegalArgumentException (erreur de l'appelant, pas un plan). */
    private static void validate(GameCatalog catalog, PlanRequest request, Set<ItemId> free) {
        List<String> errors = new ArrayList<>();
        request.targets().keySet().stream().filter(id -> catalog.item(id).isEmpty())
                .forEach(id -> errors.add("unknown target item " + id));
        request.surplus().keySet().stream().filter(id -> catalog.item(id).isEmpty())
                .forEach(id -> errors.add("unknown item in surplus policies " + id));
        request.surplus().forEach((id, policy) -> {
            if (free.contains(id) && policy == SurplusPolicy.ALLOWED) {
                errors.add("free source " + id + " never has a surplus (S3-4)");
            }
        });
        request.caps().keySet().stream().filter(id -> !free.contains(id))
                .forEach(id -> errors.add("cap on " + id + ", which is not a free source"));
        free.stream().filter(id -> !request.mapMaxima().containsKey(id)).sorted(Comparator.comparing(ItemId::value))
                .forEach(id -> errors.add("free source " + id + " has no map maximum (its rarity weight is 1 / maximum)"));
        if (!errors.isEmpty()) {
            throw new IllegalArgumentException("Invalid plan request: " + errors);
        }
    }

    private static Plan toPlan(GameCatalog catalog, PlanRequest request, LpModel lp, Optimisation.Result result) {
        List<RecipeUsage> usages = new ArrayList<>();
        double power = 0;
        double machines = 0;
        for (Map.Entry<Recipe, Variable> entry : lp.machines.entrySet()) {
            double n = clean(lp.value(entry.getValue(), result));
            if (n > 0) {
                Recipe recipe = entry.getKey();
                usages.add(RecipeUsage.of(recipe, n));
                power += n * recipe.power().average();
                machines += n;
            }
        }
        Map<ItemId, Rate> extraction = new LinkedHashMap<>();
        lp.extraction.forEach((item, e) -> {
            double value = clean(lp.value(e, result));
            if (value > 0) {
                extraction.put(item, Rate.perMinute(value));
            }
        });
        Map<ItemId, Surplus> surplus = new LinkedHashMap<>();
        Map<ItemId, Rate> surplusRates = new LinkedHashMap<>();
        double sinkPoints = 0;
        for (Map.Entry<ItemId, Variable> entry : lp.surplus.entrySet()) {
            double value = clean(lp.value(entry.getValue(), result));
            if (value > 0) {
                Item item = catalog.item(entry.getKey()).orElseThrow();
                double points = item.sinkable() ? value * item.sinkPoints() : 0;
                surplus.put(item.id(), new Surplus(item.id(), Rate.perMinute(value), points));
                surplusRates.put(item.id(), Rate.perMinute(value));
                sinkPoints += points;
            }
        }
        FlowGraph graph = FlowGraph.of(catalog.items().stream().map(Item::id).toList(), usages, extraction,
                request.targets(), surplusRates);
        return new Plan(usages, request.targets(), extraction, surplus, sinkPoints, power, machines, graph);
    }

    /** Ramène à 0 le bruit du solveur ; une valeur non finie est un bug du solveur. */
    private static double clean(double value) {
        if (!Double.isFinite(value)) {
            throw new IllegalStateException("LP solver returned a non-finite value " + value);
        }
        return Math.abs(value) < ZERO ? 0 : value;
    }
}
