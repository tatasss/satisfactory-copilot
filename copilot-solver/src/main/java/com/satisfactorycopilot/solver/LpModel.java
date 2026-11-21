package com.satisfactorycopilot.solver;

import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.Item;
import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.domain.Recipe;
import org.ojalgo.optimisation.Expression;
import org.ojalgo.optimisation.ExpressionsBasedModel;
import org.ojalgo.optimisation.Optimisation;
import org.ojalgo.optimisation.Variable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Programme linéaire d'une demande (S-02), avec des variables explicites :
 * <ul>
 *   <li>nᵣ ≥ 0 machines par recette disponible ;</li>
 *   <li>eₛ ∈ [0, plafond] extraction par source libre ;</li>
 *   <li>sᵢ ≥ 0 surplus, seulement pour un item dont le surplus est {@link SurplusPolicy#ALLOWED} : un item
 *       {@link SurplusPolicy#FORBIDDEN} n'a pas de variable, son surplus est nul par construction.</li>
 * </ul>
 * Bilan de chaque item : Σᵣ netᵣ,ᵢ × nᵣ + eᵢ − sᵢ = cibleᵢ. Chaque critère est une {@link Expression} à part, pour que
 * T2 puisse la minimiser puis la figer. Les valeurs se lisent par {@link Variable}, jamais par position.
 */
final class LpModel {

    final ExpressionsBasedModel model = new ExpressionsBasedModel();
    final Map<Recipe, Variable> machines = new LinkedHashMap<>();
    final Map<ItemId, Variable> extraction = new LinkedHashMap<>();
    final Map<ItemId, Variable> surplus = new LinkedHashMap<>();
    /** Critère S3-2 : Σ extraction / maximum de la carte. */
    final Expression weightedResources;

    LpModel(GameCatalog catalog, PlanRequest request, List<Recipe> recipes, List<Item> sources, Set<ItemId> free) {
        Map<Recipe, Map<ItemId, Double>> net = new LinkedHashMap<>();
        for (Recipe recipe : recipes) {
            machines.put(recipe, model.newVariable("n:" + recipe.id().value()).lower(0));
            net.put(recipe, NetRates.perMachine(recipe));
        }
        weightedResources = model.newExpression("criterion:weightedResources");
        for (Item source : sources) {
            Variable e = model.newVariable("e:" + source.id().value()).lower(0)
                    .upper(PlanRules.cap(source.id(), request).perMinute());
            extraction.put(source.id(), e);
            weightedResources.set(e, 1 / request.mapMaxima().get(source.id()).perMinute());
        }
        for (Item item : catalog.items()) {
            Expression balance = model.newExpression("balance:" + item.id().value());
            net.forEach((recipe, coefficients) -> {
                Double c = coefficients.get(item.id());
                if (c != null && c != 0) {
                    balance.set(machines.get(recipe), c);
                }
            });
            Variable e = extraction.get(item.id());
            if (e != null) {
                balance.set(e, 1);
            }
            if (PlanRules.policy(item, request, free) == SurplusPolicy.ALLOWED) {
                Variable s = model.newVariable("s:" + item.id().value()).lower(0);
                surplus.put(item.id(), s);
                balance.set(s, -1);
            }
            balance.level(PlanRules.target(item.id(), request));
        }
    }

    /** Minimise ce critère seul (T2 : les autres auront été figés en contraintes). */
    Optimisation.Result minimise(Expression criterion) {
        criterion.weight(1);
        return model.minimise();
    }

    double value(Variable variable, Optimisation.Result result) {
        return result.doubleValue(model.indexOf(variable));
    }
}
