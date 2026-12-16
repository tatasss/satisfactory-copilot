package com.satisfactorycopilot.solver;

import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.Item;
import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.domain.PowerRange;
import com.satisfactorycopilot.domain.Rate;
import com.satisfactorycopilot.domain.Recipe;
import com.satisfactorycopilot.domain.RecipeId;
import org.ojalgo.optimisation.Optimisation;
import org.ojalgo.optimisation.Variable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.LongAdder;
import java.util.stream.Collectors;

/**
 * Planificateur (D-01, étape 3) : valide la demande, lance le diagnostic d'atteignabilité (S3-5), résout le
 * {@link LpModel} niveau par niveau (critères lexicographiques, T2), puis fait vérifier chaque plan (D-16). Si les
 * cibles sont infaisables, ou en mode maximiser, un LP de λ donne la fraction atteignable et ses goulots (T3).
 * <p>
 * Tout suit l'ordre du catalogue ({@link GameCatalog#availableRecipes}, {@link GameCatalog#items()}), jamais celui
 * d'un {@code Set} (R-03).
 */
public final class ProductionPlanner {

    /** En deçà, un débit ou un nombre de machines issu du LP est considéré comme nul. */
    static final double ZERO = 1e-9;

    /**
     * Marge absolue du figement, dans l'unité du niveau (ppm de la carte, MW, machines, unités/min), multipliée par
     * min(1, plus petite cible) pour rester négligeable même avec une cible minuscule (revue de T2). Elle évite qu'un
     * optimum nul fige un niveau à 0 exactement (R-03).
     */
    static final double FREEZE_ABSOLUTE = 1e-6;

    /**
     * Passe de nettoyage, en complément des coûts réduits (T5) : recettes sous {@link #DUST} × le plus grand nombre de
     * machines du plan. Le plan nettoyé est retenu seulement si le premier niveau reste sous sa borne figée d'origine et
     * si chaque niveau suivant reste sous sa valeur d'origine × (1 + {@link #CLEANUP_SLACK}) + marge ; sinon on revient
     * au plan d'origine.
     */
    static final double DUST = 1e-4;
    static final double CLEANUP_SLACK = 1e-3;

    /** Seuil relatif d'un coût réduit non nul (prototype de la revue de T2). */
    static final double REDUCED_COST = 1e-9;

    /**
     * Part maximale du plan (relative au plus grand nombre de machines) sous laquelle l'entrée possible d'une recette
     * dans la marge du figement est de la poussière : elle est alors fixée à 0 (coûts réduits).
     */
    static final double ENTRY_DUST = 1e-3;

    /**
     * Paliers du plan à λ (revue finale) : λ* × (1 − 1e-6) d'abord, pour ne pas se résoudre sur le fil de l'optimum ; si
     * le LP lexicographique est infaisable (λ* surestimé quand les cibles ont des ordres de grandeur très différents),
     * ou si un niveau suivant y rompt numériquement ({@link LevelBreakdown}, T7), on redescend. Le λ annoncé est celui
     * du plan vérifié, qui peut donc sous-estimer λ* dans ces cas.
     */
    static final double[] SCALE_STEPS = {1 - 1e-6, 1 - 1e-4, 1 - 1e-2, 0.5, 0.1};

    /**
     * Au-delà de ce débit (λ × la plus grande cible, en unités/min), λ est tenu pour non borné, même si le solveur n'a
     * pas rendu l'état UNBOUNDED (R-02) : des milliers de fois tout ce que la carte peut extraire. Porter la garde sur λ
     * la rendait dépendante de l'échelle des proportions (revue finale : 1e-6/min passait pour illimité).
     */
    static final double MAX_THROUGHPUT = 1e9;

    /**
     * Nombre de reprises d'un niveau sans presolve (T6) depuis le chargement de la classe : observation seulement, pour
     * les sentinelles du presolve d'ojAlgo (issue #58) et pour les balayages. Jamais remis à zéro : un test lit l'écart
     * avant et après, ce qui ne vaut qu'en exécution séquentielle des tests.
     */
    static final LongAdder PRESOLVE_RETRIES = new LongAdder();

    public PlanResult plan(GameCatalog catalog, PlanRequest request) {
        List<Item> sources = catalog.freeSources();
        Set<ItemId> free = sources.stream().map(Item::id).collect(Collectors.toSet());
        validate(catalog, request, free);
        List<Recipe> recipes = request.availableRecipes(catalog);
        Optional<Infeasible> unreachable = Reachability.check(catalog, recipes, free, request.targets());
        if (unreachable.isPresent()) {
            return unreachable.get();
        }
        return solve(catalog, request, recipes, sources, free);
    }

    /**
     * Le seul diagnostic préalable de {@link #plan} (S3-5), sans LP : le même {@link Infeasible} {@code UNREACHABLE}
     * que {@code plan} rendrait, ou vide si toutes les cibles sont atteignables. Sert aux essais rapides de
     * progressions (recherches du MAM qui manquent, D-112).
     *
     * @throws IllegalArgumentException pour une demande que {@link #plan} refuserait
     */
    public Optional<Infeasible> unreachable(GameCatalog catalog, PlanRequest request) {
        Set<ItemId> free = catalog.freeSources().stream().map(Item::id).collect(Collectors.toSet());
        validate(catalog, request, free);
        return Reachability.check(catalog, request.availableRecipes(catalog), free, request.targets());
    }

    private PlanResult solve(GameCatalog catalog, PlanRequest request, List<Recipe> recipes, List<Item> sources,
                             Set<ItemId> free) {
        if (request.mode() == PlanMode.FIXED) {
            Optional<Plan> plan = lexicographic(catalog, request, recipes, sources, free, 1, List.of());
            if (plan.isPresent()) {
                return verified(catalog, request, plan.get());
            }
        }
        return scaled(catalog, request, recipes, sources, free);
    }

    /**
     * Facteur d'échelle (D-13, D-14) : maximise λ, nomme les goulots d'après les duaux, puis planifie λ × cibles avec
     * les critères de la demande. Mode fixe : {@link Infeasible} avec le plan partiel ; mode maximiser : le plan. Un LP
     * de λ UNBOUNDED en mode fixe est d'abord repris sans la borne λ ≤ 1 ({@link #retryWithoutUnitBound}, T8).
     */
    private static PlanResult scaled(GameCatalog catalog, PlanRequest request, List<Recipe> recipes, List<Item> sources,
                                     Set<ItemId> free) {
        ScaleSolve solve = retryWithoutUnitBound(request.mode(),
                ScaleSolve.of(LpModel.maxScale(catalog, request, recipes, sources, free), false), s -> s.result().getState(),
                () -> ScaleSolve.of(LpModel.maxScaleWithoutUnitBound(catalog, request, recipes, sources, free), true));
        LpModel lp = solve.lp();
        Optimisation.Result result = solve.result();
        double largest = request.targets().values().stream().mapToDouble(Rate::perMinute).max().orElseThrow();
        boolean unbounded = result.getState() == Optimisation.State.UNBOUNDED
                || result.getState().isOptimal() && lp.lambda(result) * largest > MAX_THROUGHPUT;
        if (unbounded && request.mode() == PlanMode.MAXIMISE) {
            List<ItemId> targets = List.copyOf(request.targets().keySet());
            return new Unbounded(targets, "unbounded: no capped resource limits " + targets);
        }
        if (unbounded) {
            // λ ≤ 1 en mode fixe, et la reprise sans cette borne (U-03) n'y change rien : un bug.
            throw new IllegalStateException("scale LP ended in state " + result.getState() + " in fixed mode"
                    + (result.getState().isOptimal() ? " with lambda " + lp.lambda(result) + " above the throughput guard"
                    : "") + (solve.retried() ? ", after a retry without the unit bound" : ""));
        }
        if (!result.getState().isOptimal()) {
            // λ = 0 est toujours faisable : un autre état est une rupture numérique (cibles d'ordres de grandeur très
            // différents, revue finale). Un résultat explicite plutôt qu'une exception, sans goulot connu.
            return new Infeasible(Infeasible.Reason.LP_INFEASIBLE, List.of(), List.of(), "the scale LP failed numerically"
                    + " (state " + result.getState() + "); targets of very different magnitudes?", 0, Optional.empty(),
                    List.of());
        }
        List<Bottleneck> bottlenecks = bottlenecks(catalog, request, free, lp, result);
        double best = usableScale(request.mode(), lp.lambda(result));
        if (!Double.isFinite(best)) {
            throw new IllegalStateException("scale LP returned a non-finite lambda " + best);
        }
        double smallest = request.targets().values().stream().mapToDouble(Rate::perMinute).min().orElseThrow();
        Optional<Map.Entry<Double, Plan>> found = descend(best, smallest, lambda ->
                lexicographic(catalog, request.scaled(lambda), recipes, sources, free, lambda, bottlenecks));
        if (found.isPresent()) {
            double lambda = found.get().getKey();
            Plan plan = verified(catalog, request, found.get().getValue());
            if (request.mode() == PlanMode.MAXIMISE) {
                return plan;
            }
            return new Infeasible(Infeasible.Reason.LP_INFEASIBLE, List.of(), List.of(),
                    "the targets are reachable only up to a fraction of " + lambda + "; bottlenecks: " + bottlenecks,
                    lambda, Optional.of(plan), bottlenecks);
        }
        return new Infeasible(Infeasible.Reason.LP_INFEASIBLE, List.of(), List.of(),
                "nothing of the targets can be produced within the caps and surplus policies; bottlenecks: "
                        + bottlenecks, 0, Optional.empty(), bottlenecks);
    }

    /** Un LP de λ et son résultat. */
    private record ScaleSolve(LpModel lp, Optimisation.Result result, boolean retried) {
        static ScaleSolve of(LpModel lp, boolean retried) {
            return new ScaleSolve(lp, lp.maximiseScale(), retried);
        }
    }

    /**
     * Reprise du LP de λ (T8, U-01, U-03, U-04) : en mode fixe, avec la borne λ ≤ 1, ojAlgo rend parfois UNBOUNDED à
     * tort ({LiquidTurboFuel 9 × 10⁷, SpaceElevatorPart_9 0,5}, [POWER], base MAX, ε = 1 % ; optimal en mode
     * maximiser). Cette borne est redondante, puisqu'on n'arrive au LP de λ en mode fixe que si λ = 1 est infaisable
     * (pourvu que le premier niveau, résolu avec presolve, et ce LP, sans presolve, soient d'accord) :
     * seul ce cas est résolu une seconde fois sans elle, et la reprise remplace le premier essai quel que soit son état
     * (encore UNBOUNDED : exception ; non optimale : λ = 0 sans goulot). En mode maximiser, UNBOUNDED est une vraie
     * réponse. Générique pour être testée sur des états simulés, le faux UNBOUNDED ne se construisant pas à la main.
     */
    static <T> T retryWithoutUnitBound(PlanMode mode, T first, java.util.function.Function<T, Optimisation.State> state,
                                       java.util.function.Supplier<T> withoutUnitBound) {
        if (mode == PlanMode.FIXED && state.apply(first) == Optimisation.State.UNBOUNDED) {
            return withoutUnitBound.get();
        }
        return first;
    }

    /**
     * λ utilisable pour l'échelle des paliers (T8, U-02) : ramené à 1 au plus en mode fixe, où la reprise sans borne
     * pourrait rendre λ ≥ 1 par bruit (λ = 1 a déjà échoué) ; tel quel en mode maximiser.
     */
    static double usableScale(PlanMode mode, double lambda) {
        return mode == PlanMode.FIXED ? Math.min(1, lambda) : lambda;
    }

    /**
     * Descente des paliers de λ ({@link #SCALE_STEPS} × λ*) : renvoie le premier palier dont l'essai aboutit, avec son
     * λ ; sans rupture antérieure, vide si aucun n'aboutit ou si λ × la plus petite cible tombe sous
     * {@link PlanRequest#MIN_TARGET}. Une
     * {@link LevelBreakdown} (niveau suivant rompu même sans presolve) fait essayer le palier suivant, comme un premier
     * niveau infaisable (T7, E-01) ; si aucun palier n'aboutit, la dernière est levée, avec son palier dans le message,
     * plutôt que d'annoncer λ = 0, ce qui masquerait une rupture numérique (E-03). Toute autre exception sort aussitôt.
     */
    static <T> Optional<Map.Entry<Double, T>> descend(double best, double smallest,
                                                      java.util.function.DoubleFunction<Optional<T>> attempt) {
        LevelBreakdown breakdown = null;
        double brokenStep = 0;
        double brokenLambda = 0;
        for (double step : SCALE_STEPS) {
            double lambda = Math.max(0, best) * step;
            if (lambda * smallest < PlanRequest.MIN_TARGET) {
                break;
            }
            try {
                Optional<T> found = attempt.apply(lambda);
                if (found.isPresent()) {
                    return Optional.of(Map.entry(lambda, found.get()));
                }
            } catch (LevelBreakdown e) {
                breakdown = e;
                brokenStep = step;
                brokenLambda = lambda;
            }
        }
        if (breakdown != null) {
            // Le message dit aussi quel palier a rompu, pour le journal (le 500 n'a pas de détail).
            throw new LevelBreakdown(breakdown.getMessage() + " (scale ladder exhausted, last breakdown at step "
                    + brokenStep + " × λ*, λ = " + brokenLambda + ")", breakdown);
        }
        return Optional.empty();
    }

    /**
     * Goulots du LP de λ, dans l'ordre du catalogue. Duaux au sens d'ojAlgo (variation de λ par unité de hausse de la
     * limite active) : un plafond saturé dont le coût réduit est positif, un bilan strict dont le dual est positif
     * (forcer un excédent, c'est-à-dire autoriser un surplus, ferait monter λ). Seuil relatif {@link #REDUCED_COST}.
     */
    private static List<Bottleneck> bottlenecks(GameCatalog catalog, PlanRequest request, Set<ItemId> free, LpModel lp,
                                                Optimisation.Result result) {
        Map<Object, Double> duals = new HashMap<>();
        result.getDualValues().forEach(kp -> duals.merge(kp.getKey().left(), kp.doubleValue(), Double::sum));
        if (duals.isEmpty() || result.getReducedGradient().isEmpty()) {
            throw new IllegalStateException("scale LP gave no dual values: bottlenecks cannot be named");
        }
        org.ojalgo.structure.Access1D<?> reduced = result.getReducedGradient().get().get();
        double scale = duals.values().stream().mapToDouble(Math::abs).max().orElse(0);
        for (Variable e : lp.extraction.values()) {
            scale = Math.max(scale, Math.abs(reduced.doubleValue(lp.model.indexOf(e))));
        }
        double threshold = REDUCED_COST * scale;
        List<Bottleneck> bottlenecks = new ArrayList<>();
        for (Item item : catalog.items()) {
            Variable e = lp.extraction.get(item.id());
            if (e != null) {
                double cap = PlanRules.cap(item.id(), request).perMinute();
                if (lp.value(e, result) >= cap - PlanVerifier.TOLERANCE * Math.max(1, cap)
                        && reduced.doubleValue(lp.model.indexOf(e)) > threshold) {
                    bottlenecks.add(new Bottleneck(Bottleneck.Kind.CAP, item.id()));
                }
            }
            if (!lp.surplus.containsKey(item.id())
                    && duals.getOrDefault(lp.balances.get(item.id()), 0.0) > threshold) {
                bottlenecks.add(new Bottleneck(Bottleneck.Kind.FORBIDDEN_SURPLUS, item.id()));
            }
        }
        return bottlenecks;
    }

    /** D-16 : un plan qui ne passe pas le vérificateur est un bug du solveur, jamais un résultat. */
    private static Plan verified(GameCatalog catalog, PlanRequest request, Plan plan) {
        List<String> violations = PlanVerifier.verify(catalog, request, plan);
        if (!violations.isEmpty()) {
            throw new IllegalStateException("solver produced an invalid plan: " + violations);
        }
        return plan;
    }

    /**
     * Lexicographique (D-03, L-02) : un LP par niveau ; vide si le premier niveau est infaisable. L'optimum de chaque
     * niveau est figé pour les suivants, et les recettes qui ne pourraient y entrer que comme poussière sont fixées à 0
     * (revue de T2). Un niveau suivant qui ne sort pas optimal est repris une fois sans presolve (T6) ; s'il échoue encore,
     * {@link LevelBreakdown} est levée (une {@code IllegalStateException} ordinaire au premier niveau). Le plan porte
     * {@code scale} et {@code bottlenecks} tels quels ; il n'est pas encore vérifié.
     */
    private static Optional<Plan> lexicographic(GameCatalog catalog, PlanRequest request, List<Recipe> recipes,
            List<Item> sources, Set<ItemId> free, double scale, List<Bottleneck> bottlenecks) {
        double margin = FREEZE_ABSOLUTE * Math.min(1, request.targets().values().stream()
                .mapToDouble(Rate::perMinute).min().orElse(1));
        List<Level> levels = new ArrayList<>(request.criteria());
        Map<Level, Double> frozen = new LinkedHashMap<>();
        Map<Level, Double> optima = new LinkedHashMap<>();
        Set<Recipe> fixed = new HashSet<>();
        LpModel lp = null;
        Optimisation.Result result = null;
        for (int k = 0; k < levels.size(); k++) {
            Level level = levels.get(k);
            if (k > 0 && lp.evaluate(level, result) <= margin) {
                // Déjà optimal (coefficients ≥ 0 sur des variables ≥ 0) : le résoudre ne ferait que déplacer le plan
                // dans la marge des niveaux précédents.
                frozen.put(level, margin);
                optima.put(level, 0.0);
                continue;
            }
            lp = new LpModel(catalog, request, recipes, sources, free, frozen, fixed);
            if (k == 0 && lp.hasPenalty()) {
                levels.add(SurplusPenalty.SURPLUS_PENALTY); // L-03 : toujours en dernier
            }
            result = lp.minimise(level);
            if (k > 0 && !result.getState().isOptimal()) {
                // T6 (Q-01) : avec une cible minuscule, le presolve d'ojAlgo peut rendre INFEASIBLE un niveau suivant ;
                // le même modèle sans presolve aboutit. 58.1.0 a corrigé le cas de T6 (issue #58) mais d'autres cibles
                // minuscules en déclenchent encore (balayage de la montée). Le presolve reste la règle : sans lui,
                // d'autres cas échouent (balayage de T6).
                PRESOLVE_RETRIES.increment();
                lp = LpModel.withoutPresolve(catalog, request, recipes, sources, free, frozen, fixed);
                result = lp.minimise(level);
            }
            if (k == 0 && result.getState() == Optimisation.State.INFEASIBLE) {
                return Optional.empty();
            }
            if (!result.getState().isOptimal()) {
                // Échec numérique, état inattendu, ou niveau suivant infaisable malgré la tolérance (R-03) : un bug à
                // signaler, pas une infaisabilité, sauf dans l'échelle de λ, où un niveau suivant rompu fait essayer le
                // palier suivant ({@link #descend}, T7). Critères ≥ 0 minimisés : jamais non borné.
                String message = "LP solver ended in state " + result.getState() + " at level " + level;
                throw k > 0 ? new LevelBreakdown(message) : new IllegalStateException(message);
            }
            double optimum = lp.evaluate(level, result);
            double bound = optimum * (1 + request.freezeTolerance()) + margin;
            frozen.put(level, bound);
            optima.put(level, optimum);
            fixed.addAll(onlyDustWithinTheFreeze(lp, result, bound - optimum));
        }
        if (levels.size() >= 2) {
            Map.Entry<LpModel, Optimisation.Result> cleaned = cleanup(catalog, request, recipes, sources, free, levels,
                    optima, fixed, margin, lp, result);
            lp = cleaned.getKey();
            result = cleaned.getValue();
        }
        List<Objective> objectives = new ArrayList<>();
        for (Level level : levels) {
            objectives.add(new Objective(level, lp.evaluate(level, result)));
        }
        return Optional.of(toPlan(catalog, request, lp, result, objectives, scale, bottlenecks));
    }

    /**
     * Recettes à 0 qui ne pourraient entrer, dans la marge du figement, que comme poussière. À l'optimum d'un niveau,
     * toute solution dont ce niveau reste sous sa borne vérifie xⱼ ≤ marge / coût réduitⱼ ; si ce plafond est sous
     * {@link #ENTRY_DUST} × le plus grand nombre de machines, la recette est fixée à 0 pour les niveaux suivants. Avec la
     * tolérance par défaut, cela revient au lexicographique exact ; avec un ε choisi (1 %), un vrai compromis reste
     * possible (L-02).
     */
    private static Set<Recipe> onlyDustWithinTheFreeze(LpModel lp, Optimisation.Result result, double slack) {
        Optional<?> gradient = result.getReducedGradient();
        if (gradient.isEmpty()) {
            return Set.of();
        }
        org.ojalgo.structure.Access1D<?> reduced = result.getReducedGradient().get().get();
        double scale = 0;
        for (long i = 0; i < reduced.count(); i++) {
            scale = Math.max(scale, Math.abs(reduced.doubleValue(i)));
        }
        double largest = lp.machines.values().stream().mapToDouble(n -> lp.value(n, result)).max().orElse(0);
        Set<Recipe> zero = new HashSet<>();
        for (Map.Entry<Recipe, org.ojalgo.optimisation.Variable> e : lp.machines.entrySet()) {
            double cost = Math.abs(reduced.doubleValue(lp.model.indexOf(e.getValue())));
            if (lp.value(e.getValue(), result) <= ZERO && cost > REDUCED_COST * Math.max(1, scale)
                    && slack / cost < ENTRY_DUST * largest) {
                zero.add(e.getKey());
            }
        }
        return zero;
    }

    /**
     * Passe de nettoyage (au moins deux niveaux, T5) : la poussière est forcée à 0 et le lexicographique est rejoué sur
     * le <b>support du plan</b>, les recettes à 0 restant à 0 (N-01), avec la même règle que la boucle principale pour un
     * niveau déjà nul. Sans cette restriction, retirer une
     * poussière en faisait entrer une autre. Le gradient réduit d'ojAlgo ne suffit pas à l'écarter en amont : sous
     * dégénérescence, il vaut 0 pour des recettes au vrai coût d'entrée (relevé de T5).
     * <p>
     * Le plan nettoyé n'est retenu que si son premier niveau reste sous sa borne figée d'origine (N-02) et si chaque
     * niveau suivant reste sous sa valeur dans le plan d'origine × (1 + {@link #CLEANUP_SLACK}) + marge (N-03) ;
     * sinon, on garde le plan d'origine. Chaque niveau rejoué est figé au plus à cette limite, pour que le plan final la
     * respecte aussi. Un critère secondaire peut donc rendre ce que la poussière lui faisait gagner sur la marge du
     * figement. Limite : si retirer la poussière demande une recette à 0 dans le plan d'origine, le rejeu est infaisable
     * et la poussière reste.
     */
    private static Map.Entry<LpModel, Optimisation.Result> cleanup(GameCatalog catalog, PlanRequest request,
            List<Recipe> recipes, List<Item> sources, Set<ItemId> free, List<Level> levels, Map<Level, Double> optima,
            Set<Recipe> fixed, double margin, LpModel lp, Optimisation.Result result) {
        Set<Recipe> dust = dust(lp, result);
        if (dust.isEmpty()) {
            return Map.entry(lp, result);
        }
        Set<Recipe> excluded = new HashSet<>(fixed);
        excluded.addAll(dust);
        lp.machines.forEach((recipe, n) -> {
            if (lp.value(n, result) <= ZERO) {
                excluded.add(recipe);
            }
        });
        Map<Level, Double> frozen = new LinkedHashMap<>();
        LpModel cleaned = null;
        Optimisation.Result cleanedResult = null;
        for (int k = 0; k < levels.size(); k++) {
            Level level = levels.get(k);
            if (k > 0 && cleaned.evaluate(level, cleanedResult) <= margin) {
                // Même règle que la boucle principale : un niveau déjà nul n'est pas résolu, son objectif identiquement
                // nul laisserait les niveaux précédents dériver jusqu'à leur limite (second avis de T5).
                frozen.put(level, margin);
                continue;
            }
            cleaned = new LpModel(catalog, request, recipes, sources, free, frozen, excluded);
            cleanedResult = cleaned.minimise(level);
            if (!cleanedResult.getState().isOptimal()) {
                return Map.entry(lp, result);
            }
            double value = cleaned.evaluate(level, cleanedResult);
            double limit = k == 0
                    ? optima.get(level) * (1 + request.freezeTolerance()) + margin
                    : lp.evaluate(level, result) * (1 + CLEANUP_SLACK) + margin;
            if (value > limit) {
                return Map.entry(lp, result);
            }
            // Figé au plus à sa limite : sinon les niveaux suivants dépensent la nouvelle marge et le plan final la
            // dépasse (revue de T5 : jusqu'à +0,9 % à ε = 1 %).
            frozen.put(level, Math.min(value * (1 + request.freezeTolerance()) + margin, limit));
        }
        return Map.entry(cleaned, cleanedResult);
    }

    /** Poussière : recettes utilisées sous {@link #DUST} × le plus grand nombre de machines du plan. */
    private static Set<Recipe> dust(LpModel lp, Optimisation.Result result) {
        Map<Recipe, Double> used = new LinkedHashMap<>();
        lp.machines.forEach((recipe, n) -> {
            double value = lp.value(n, result);
            if (value > ZERO) {
                used.put(recipe, value);
            }
        });
        double largest = used.values().stream().mapToDouble(Double::doubleValue).max().orElse(0);
        return used.entrySet().stream().filter(e -> e.getValue() < DUST * largest).map(Map.Entry::getKey)
                .collect(Collectors.toSet());
    }

    /** Demande cohérente avec le catalogue ; sinon IllegalArgumentException (erreur de l'appelant, pas un plan). */
    private static void validate(GameCatalog catalog, PlanRequest request, Set<ItemId> free) {
        List<String> errors = new ArrayList<>();
        request.targets().keySet().stream().filter(id -> catalog.item(id).isEmpty())
                .forEach(id -> errors.add("unknown target item " + id));
        request.surplus().keySet().stream().filter(id -> catalog.item(id).isEmpty())
                .forEach(id -> errors.add("unknown item in surplus policies " + id));
        request.surplus().forEach((id, policy) -> {
            if (free.contains(id) && policy != SurplusPolicy.FORBIDDEN) {
                errors.add("free source " + id + " never has a surplus (S3-4)");
            }
        });
        request.caps().keySet().stream().filter(id -> !free.contains(id))
                .forEach(id -> errors.add("cap on " + id + ", which is not a free source"));
        free.stream().filter(id -> !request.mapMaxima().containsKey(id)).sorted(Comparator.comparing(ItemId::value))
                .forEach(id -> errors.add("free source " + id + " has no map maximum (its rarity weight is 1 / maximum)"));
        request.excludedRecipes().stream().filter(id -> catalog.recipe(id).isEmpty())
                .sorted(Comparator.comparing(RecipeId::value))
                .forEach(id -> errors.add("unknown excluded recipe " + id));
        if (!errors.isEmpty()) {
            throw new IllegalArgumentException("Invalid plan request: " + errors);
        }
    }

    private static Plan toPlan(GameCatalog catalog, PlanRequest request, LpModel lp, Optimisation.Result result,
                               List<Objective> objectives, double scale, List<Bottleneck> bottlenecks) {
        List<RecipeUsage> usages = new ArrayList<>();
        double minPower = 0;
        double maxPower = 0;
        double clockedMin = 0;
        double clockedMax = 0;
        double machines = 0;
        for (Map.Entry<Recipe, Variable> entry : lp.machines.entrySet()) {
            double n = clean(lp.value(entry.getValue(), result));
            if (n > 0) {
                Recipe recipe = entry.getKey();
                RecipeUsage usage = RecipeUsage.of(recipe, n);
                usages.add(usage);
                minPower += n * recipe.power().minMW();
                maxPower += n * recipe.power().maxMW();
                clockedMin += usage.clockedPower().minMW();
                clockedMax += usage.clockedPower().maxMW();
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
        PlanPower power = new PlanPower(new PowerRange(minPower, maxPower), new PowerRange(clockedMin, clockedMax));
        return new Plan(usages, request.targets(), extraction, surplus, sinkPoints, power, machines, graph, objectives,
                scale, bottlenecks);
    }

    /**
     * Niveau suivant (k > 0) non optimal, même repris sans presolve : une rupture numérique. Hors de l'échelle de λ,
     * c'est un bug signalé tel quel (Q-02, E-02) ; dans l'échelle, elle fait essayer le palier suivant (T7, E-01).
     */
    static final class LevelBreakdown extends IllegalStateException {
        LevelBreakdown(String message) {
            super(message);
        }

        LevelBreakdown(String message, LevelBreakdown cause) {
            super(message, cause);
        }
    }

    /** Ramène à 0 le bruit du solveur ; une valeur non finie est un bug du solveur. */
    private static double clean(double value) {
        if (!Double.isFinite(value)) {
            throw new IllegalStateException("LP solver returned a non-finite value " + value);
        }
        return Math.abs(value) < ZERO ? 0 : value;
    }
}
