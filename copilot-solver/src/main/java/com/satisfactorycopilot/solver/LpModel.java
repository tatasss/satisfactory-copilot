package com.satisfactorycopilot.solver;

import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.Item;
import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.domain.Rate;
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
 *   <li>sᵢ ≥ 0 surplus, seulement pour un item dont le surplus est {@link SurplusPolicy#ALLOWED} ou
 *       {@link SurplusPolicy#PENALIZED} : un item {@link SurplusPolicy#FORBIDDEN} n'a pas de variable, son surplus est
 *       nul par construction.</li>
 * </ul>
 * Bilan de chaque item : Σᵣ netᵣ,ᵢ × nᵣ + eᵢ − sᵢ = cibleᵢ.
 * <p>
 * Chaque niveau de l'objectif ({@link Criterion}, {@link SurplusPenalty}) est une {@link Expression} à part, dont les
 * coefficients sont gardés pour l'évaluer. Les niveaux déjà optimisés sont figés en bornes supérieures (D-03, L-02) :
 * le modèle est reconstruit pour chaque niveau. Les valeurs se lisent par {@link Variable}, jamais par position.
 * <p>
 * Mode λ ({@link #maxScale}, T3) : une variable λ ≥ 0 multiplie les cibles, Σ net·n + e − s − cible × λ = 0, et on
 * maximise λ (borné à 1 en mode fixe, D-13, sauf reprise {@link #maxScaleWithoutUnitBound} ; sans borne en mode
 * maximiser, D-14). La variable du modèle est
 * λ' = λ × la plus grande cible, de coefficients −cible / plus grande ∈ [−1, 0[ : avec λ lui-même, une cible de
 * 10⁶/min donnait λ ≈ 10⁻³ et le solveur rendait 0 (dérive de 0,2 % dès 10⁵, balayage de T3). Lire λ par
 * {@link #lambda}. Ce modèle-là est résolu sans
 * presolve : les duaux nomment les goulots, et le presolve d'ojAlgo resserre des bornes implicites (un plafond non
 * saturé captait le dual du vrai goulot, sonde de T3).
 */
final class LpModel {

    /** Millionièmes de la carte : unité du critère des ressources pondérées. */
    static final double PPM = 1e6;

    /**
     * Environnement sans presolve : pour le mode λ, dont les duaux doivent être ceux du modèle tel qu'il est écrit, et
     * pour la reprise d'un niveau en échec ({@link #withoutPresolve}).
     */
    private static final Optimisation.Environment WITHOUT_PRESOLVE = environmentWithoutPresolve();

    final ExpressionsBasedModel model;
    /** λ' = λ × {@link #norm} en mode λ, sinon {@code null}. */
    final Variable scale;
    /** Plus grande cible en mode λ (1 sinon) : λ = λ' / norm. */
    private final double norm;
    /** Bilan de chaque item, dans l'ordre du catalogue (duaux du mode λ). */
    final Map<ItemId, Expression> balances = new LinkedHashMap<>();
    final Map<Recipe, Variable> machines = new LinkedHashMap<>();
    final Map<ItemId, Variable> extraction = new LinkedHashMap<>();
    final Map<ItemId, Variable> surplus = new LinkedHashMap<>();
    private final Map<Level, Map<Variable, Double>> levels = new LinkedHashMap<>();
    private final Map<Level, Expression> expressions = new LinkedHashMap<>();

    /**
     * @param frozen   borne supérieure de chaque niveau déjà optimisé, dans son unité
     * @param excluded recettes forcées à 0 : coût réduit non nul à un niveau précédent, ou poussière nettoyée
     */
    LpModel(GameCatalog catalog, PlanRequest request, List<Recipe> recipes, List<Item> sources, Set<ItemId> free,
            Map<Level, Double> frozen, Set<Recipe> excluded) {
        this(catalog, request, recipes, sources, free, frozen, excluded, false, true);
    }

    /**
     * Même modèle, sans presolve (T6, Q-01) : reprise d'un niveau en échec. Avec une cible minuscule, le presolve
     * d'ojAlgo fixe une variable au milieu d'un intervalle plus étroit que sa tolérance, au-delà du figement.
     */
    static LpModel withoutPresolve(GameCatalog catalog, PlanRequest request, List<Recipe> recipes, List<Item> sources,
                                   Set<ItemId> free, Map<Level, Double> frozen, Set<Recipe> excluded) {
        return new LpModel(catalog, request, recipes, sources, free, frozen, excluded, false, false);
    }

    /** Modèle du facteur d'échelle λ, à maximiser par {@link #maximiseScale()}. */
    static LpModel maxScale(GameCatalog catalog, PlanRequest request, List<Recipe> recipes, List<Item> sources,
                            Set<ItemId> free) {
        return new LpModel(catalog, request, recipes, sources, free, Map.of(), Set.of(), true, false);
    }

    /**
     * Même modèle de λ, sans la borne λ ≤ 1 du mode fixe (T8, U-01) : reprise quand ojAlgo rend à tort UNBOUNDED avec
     * cette borne ({LiquidTurboFuel 9 × 10⁷, SpaceElevatorPart_9 0,5}). Elle est redondante, puisqu'on n'arrive au LP de
     * λ en mode fixe que si λ = 1 est infaisable, pourvu que le premier niveau (avec presolve) et ce LP (sans presolve)
     * soient d'accord : seul un UNBOUNDED déclenche donc la reprise, la borne reste la règle.
     */
    static LpModel maxScaleWithoutUnitBound(GameCatalog catalog, PlanRequest request, List<Recipe> recipes,
                                            List<Item> sources, Set<ItemId> free) {
        LpModel lp = maxScale(catalog, request, recipes, sources, free);
        lp.scale.upper(null);
        return lp;
    }

    private LpModel(GameCatalog catalog, PlanRequest request, List<Recipe> recipes, List<Item> sources,
                    Set<ItemId> free, Map<Level, Double> frozen, Set<Recipe> excluded, boolean scaled,
                    boolean presolve) {
        model = presolve ? new ExpressionsBasedModel() : WITHOUT_PRESOLVE.newModel();
        norm = scaled ? request.targets().values().stream().mapToDouble(Rate::perMinute).max().orElse(1) : 1;
        scale = scaled ? model.newVariable("lambda").lower(0) : null;
        if (scaled && request.mode() == PlanMode.FIXED) {
            scale.upper(norm);
        }
        Map<Variable, Double> weighted = new LinkedHashMap<>();
        Map<Variable, Double> power = new LinkedHashMap<>();
        Map<Variable, Double> count = new LinkedHashMap<>();
        Map<Variable, Double> penalty = new LinkedHashMap<>();
        Map<Recipe, Map<ItemId, Double>> net = new LinkedHashMap<>();
        for (Recipe recipe : recipes) {
            Variable n = model.newVariable("n:" + recipe.id().value()).lower(0);
            if (excluded.contains(recipe)) {
                n.upper(0);
            }
            machines.put(recipe, n);
            net.put(recipe, NetRates.perMachine(recipe));
            power.put(n, basis(recipe, request.powerBasis()));
            count.put(n, 1.0);
        }
        for (Item source : sources) {
            Variable e = model.newVariable("e:" + source.id().value()).lower(0)
                    .upper(PlanRules.cap(source.id(), request).perMinute());
            extraction.put(source.id(), e);
            weighted.put(e, PPM / request.mapMaxima().get(source.id()).perMinute());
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
            SurplusPolicy policy = PlanRules.policy(item, request, free);
            if (policy != SurplusPolicy.FORBIDDEN) {
                Variable s = model.newVariable("s:" + item.id().value()).lower(0);
                surplus.put(item.id(), s);
                balance.set(s, -1);
                if (policy == SurplusPolicy.PENALIZED) {
                    penalty.put(s, 1.0);
                }
            }
            double target = PlanRules.target(item.id(), request);
            if (scaled) {
                if (target != 0) {
                    balance.set(scale, -target / norm);
                }
                balance.level(0);
            } else {
                balance.level(target);
            }
            balances.put(item.id(), balance);
        }
        levels.put(Criterion.WEIGHTED_RESOURCES, weighted);
        levels.put(Criterion.POWER, power);
        levels.put(Criterion.MACHINES, count);
        levels.put(SurplusPenalty.SURPLUS_PENALTY, penalty);
        levels.forEach((level, coefficients) -> {
            Expression expression = model.newExpression("level:" + level);
            coefficients.forEach(expression::set);
            expressions.put(level, expression);
        });
        frozen.forEach((level, bound) -> expressions.get(level).upper(bound));
    }

    /** Y a-t-il au moins un surplus pénalisé, donc un niveau {@link SurplusPenalty#SURPLUS_PENALTY} à ajouter ? */
    boolean hasPenalty() {
        return !levels.get(SurplusPenalty.SURPLUS_PENALTY).isEmpty();
    }

    /** Minimise ce niveau seul ; les niveaux précédents sont figés par le constructeur. */
    Optimisation.Result minimise(Level level) {
        expressions.get(level).weight(1);
        return model.minimise();
    }

    /** Puissance d'une machine de la recette à 100 %, dans la base demandée (W-01). */
    static double basis(Recipe recipe, PowerBasis basis) {
        return switch (basis) {
            case MIN -> recipe.power().minMW();
            case AVERAGE -> recipe.power().average();
            case MAX -> recipe.power().maxMW();
        };
    }

    /** λ d'une solution du mode λ. */
    double lambda(Optimisation.Result result) {
        return value(scale, result) / norm;
    }

    /** Maximise λ (mode λ seulement). */
    Optimisation.Result maximiseScale() {
        scale.weight(1);
        return model.maximise();
    }

    /** Valeur d'un niveau pour une solution, dans son unité. */
    double evaluate(Level level, Optimisation.Result result) {
        return levels.get(level).entrySet().stream().mapToDouble(e -> e.getValue() * value(e.getKey(), result)).sum();
    }

    double value(Variable variable, Optimisation.Result result) {
        return result.doubleValue(model.indexOf(variable));
    }

    private static Optimisation.Environment environmentWithoutPresolve() {
        Optimisation.Environment environment = Optimisation.newEnvironment();
        environment.clearPresolvers();
        return environment;
    }
}
