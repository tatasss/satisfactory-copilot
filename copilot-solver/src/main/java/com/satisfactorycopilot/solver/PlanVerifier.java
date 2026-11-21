package com.satisfactorycopilot.solver;

import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.Item;
import com.satisfactorycopilot.domain.ItemAmount;
import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.domain.Rate;
import com.satisfactorycopilot.domain.Recipe;
import com.satisfactorycopilot.domain.RecipeId;
import com.satisfactorycopilot.solver.FlowGraph.Edge;
import com.satisfactorycopilot.solver.FlowGraph.Node;
import com.satisfactorycopilot.solver.FlowGraph.RecipeNode;
import com.satisfactorycopilot.solver.FlowGraph.SourceNode;
import com.satisfactorycopilot.solver.FlowGraph.SurplusNode;
import com.satisfactorycopilot.solver.FlowGraph.TargetNode;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Vérificateur indépendant du LP (D-16, R-01). Il ne lit ni le modèle ojAlgo ni {@code NetRates} : il prend les
 * recettes <em>du catalogue</em> (jamais celles que porte le plan) et recalcule lui-même chaque débit, quantité × 60 /
 * durée du cycle, pour qu'une erreur de conversion ou de signe commune au LP ne passe pas inaperçue. Il contrôle :
 * <ul>
 *   <li>les cibles du plan (celles de la demande en T1) et leur atteinte ;</li>
 *   <li>les plafonds, la politique de surplus et la disponibilité des recettes pour la progression ;</li>
 *   <li>des valeurs finies et positives ;</li>
 *   <li>tout ce que le plan annonce : surplus, points du Sink, puissance, nombre de machines, arrondis et graphe.</li>
 * </ul>
 * Seules les règles de la demande ({@link PlanRules} : politique, plafond, cible) sont partagées avec le LP : ce
 * sont la spécification du plan, pas le calcul.
 */
public final class PlanVerifier {

    /** Tolérance relative des bilans, au-dessus de celle du solveur (R-03). */
    static final double TOLERANCE = 1e-6;

    /**
     * Plancher absolu du manque toléré sur une cible (revue finale) : 10 % de {@link PlanRequest#MIN_TARGET}, au-dessus du
     * bruit absolu du solveur (jusqu'à 1,6e-8 relevé sur les vraies données) ; une cible de 1e-6/min n'est plus satisfaite par un plan vide. Les autres contrôles du bilan
     * (surplus annoncé, surplus interdit) gardent la tolérance de {@link #tolerance}.
     */
    static final double TARGET_FLOOR = 1e-7;

    /**
     * Couverture du débit par l'horloge proposée : {@code RecipeUsage.of} absorbe jusqu'à 1e-9 relatif de bruit sur n et
     * 1e-6 pas sur l'horloge (revue finale : 1e-12 rejetait 0,3 % des plans réels).
     */
    static final double CLOCK_COVER = 2e-9;

    private PlanVerifier() {
    }

    /**
     * λ (T3) : fini et positif, au plus 1 en mode fixe ; cibles du plan = λ × cibles de la demande ; goulots
     * cohérents avec la demande (un plafond sur une source libre, un bilan strict sur un item sans surplus permis, sans
     * doublon). Que λ soit maximal, ou que les goulots soient les bons, n'est pas vérifié (pas l'optimalité).
     */
    private static void checkScale(GameCatalog catalog, PlanRequest request, Plan plan, Set<ItemId> free,
                                   List<String> violations) {
        double scale = plan.scale();
        if (!(scale > 0) || !Double.isFinite(scale) || request.mode() == PlanMode.FIXED && scale > 1) {
            violations.add("plan scale " + scale + " is out of range for the " + request.mode() + " mode");
            return;
        }
        if (!plan.targets().keySet().equals(request.targets().keySet())) {
            violations.add("plan targets " + plan.targets().keySet() + " differ from the request targets "
                    + request.targets().keySet());
        }
        request.targets().forEach((item, rate) -> {
            double expected = rate.perMinute() * scale;
            Rate carried = plan.targets().get(item);
            if (carried != null && Math.abs(carried.perMinute() - expected) > tolerance(expected)) {
                violations.add("plan target of " + item + " " + carried.perMinute() + " is not the scale " + scale
                        + " times the request target " + rate.perMinute());
            }
        });
        Set<Bottleneck> seen = new HashSet<>();
        for (Bottleneck b : plan.bottlenecks()) {
            if (!seen.add(b)) {
                violations.add("bottleneck " + b + " is listed twice");
            }
            boolean consistent = switch (b.kind()) {
                case CAP -> free.contains(b.item());
                case FORBIDDEN_SURPLUS -> catalog.item(b.item())
                        .map(i -> PlanRules.policy(i, request, free) == SurplusPolicy.FORBIDDEN).orElse(false);
            };
            if (!consistent) {
                violations.add("bottleneck " + b + " contradicts the request");
            }
        }
    }

    /** Violations du plan, vide s'il est correct. */
    public static List<String> verify(GameCatalog catalog, PlanRequest request, Plan plan) {
        List<String> violations = new ArrayList<>();
        Set<RecipeId> available = catalog.availableRecipes(request.progression()).stream().map(Recipe::id)
                .collect(Collectors.toSet());
        Set<ItemId> free = catalog.freeSources().stream().map(Item::id).collect(Collectors.toSet());

        checkScale(catalog, request, plan, free, violations);
        plan.targets().keySet().stream().filter(id -> catalog.item(id).isEmpty())
                .forEach(id -> violations.add("target " + id + " is not a catalog item"));

        Map<ItemId, Double> balance = new HashMap<>();
        Map<ItemId, Double> throughput = new HashMap<>();
        Map<Flow, Double> expectedFlows = new LinkedHashMap<>();
        double machines = 0;
        double power = 0;
        double minPower = 0;
        double maxPower = 0;
        double clockedMin = 0;
        double clockedMax = 0;
        for (RecipeUsage usage : plan.recipes()) {
            RecipeId id = usage.recipe().id();
            Optional<Recipe> known = catalog.recipe(id);
            if (known.isEmpty()) {
                violations.add(id + " is not a catalog recipe");
                continue;
            }
            Recipe recipe = known.get();
            if (!recipe.equals(usage.recipe())) {
                violations.add(id + " carried by the plan differs from the catalog recipe");
            }
            if (!available.contains(id)) {
                violations.add(id + " is not available for the progression");
            }
            double n = usage.machines();
            if (!(n >= 0) || !Double.isFinite(n)) {
                violations.add(id + " has a negative or non-finite machine count " + n);
                continue;
            }
            checkRounding(usage, violations);
            machines += n;
            double perMachine = switch (request.powerBasis()) {
                case MIN -> recipe.power().minMW();
                case AVERAGE -> (recipe.power().minMW() + recipe.power().maxMW()) / 2;
                case MAX -> recipe.power().maxMW();
            };
            power += n * perMachine;
            minPower += n * recipe.power().minMW();
            maxPower += n * recipe.power().maxMW();
            // W-02, recalculé ici sans RecipeUsage.clockedPower : ⌈n⌉ × P × (x / 100)^exposant.
            double factor = usage.roundedMachines() * Math.pow(usage.clockPercent() / 100, RecipeUsage.CLOCK_EXPONENT);
            double expectedMin = recipe.power().minMW() * factor;
            double expectedMax = recipe.power().maxMW() * factor;
            if (Math.abs(usage.clockedPower().minMW() - expectedMin) > tolerance(expectedMin)
                    || Math.abs(usage.clockedPower().maxMW() - expectedMax) > tolerance(expectedMax)) {
                violations.add(id + " has a clocked power " + usage.clockedPower() + " instead of [" + expectedMin + ", "
                        + expectedMax + "]");
            }
            clockedMin += expectedMin;
            clockedMax += expectedMax;
            perMinute(recipe).forEach((item, net) -> {
                balance.merge(item, n * net, Double::sum);
                throughput.merge(item, Math.abs(n * net), Double::sum);
                if (n * net != 0) {
                    expectedFlows.merge(new Flow(new RecipeNode(id), item, net > 0), Math.abs(n * net), Double::sum);
                }
            });
        }
        plan.extraction().forEach((item, rate) -> {
            double e = rate.perMinute();
            if (!free.contains(item)) {
                violations.add(item + " is extracted but is not a free source");
                return;
            }
            if (e < 0) {
                violations.add(item + " has a negative extraction " + e);
            }
            Rate cap = PlanRules.cap(item, request);
            if (cap != null && e > cap.perMinute() + tolerance(cap.perMinute())) {
                violations.add(item + " extraction " + e + " exceeds its cap " + cap.perMinute());
            }
            balance.merge(item, e, Double::sum);
            throughput.merge(item, Math.abs(e), Double::sum);
            expectedFlows.merge(new Flow(new SourceNode(item), item, true), e, Double::sum);
        });

        Set<ItemId> items = new LinkedHashSet<>();
        catalog.items().forEach(i -> items.add(i.id()));
        items.addAll(plan.targets().keySet());
        double sinkPoints = 0;
        double penalty = 0;
        boolean anyPenalized = false;
        for (ItemId id : items) {
            Optional<Item> item = catalog.item(id);
            double target = plan.targets().getOrDefault(id, Rate.ZERO).perMinute();
            double left = balance.getOrDefault(id, 0.0) - target;
            double magnitude = Math.max(target, throughput.getOrDefault(id, 0.0));
            double tolerance = tolerance(magnitude);
            if (target > 0) {
                expectedFlows.merge(new Flow(new TargetNode(id), id, false), target, Double::sum);
            }
            if (!(left >= -(TOLERANCE * magnitude + TARGET_FLOOR))) {
                violations.add(id + " misses its target " + target + " by " + (-left));
            }
            SurplusPolicy policy = item.map(i -> PlanRules.policy(i, request, free)).orElse(SurplusPolicy.FORBIDDEN);
            boolean forbidden = policy == SurplusPolicy.FORBIDDEN;
            if (policy == SurplusPolicy.PENALIZED) {
                anyPenalized = true;
                penalty += Math.max(0, left);
            }
            Surplus reported = plan.surplus().get(id);
            double reportedRate = reported == null ? 0 : reported.rate().perMinute();
            if (forbidden && left > tolerance) {
                violations.add(id + " has a forbidden surplus " + left);
            }
            if (forbidden && reported != null) {
                violations.add(id + " reports a surplus although its surplus is forbidden");
            }
            if (!forbidden && Math.abs(reportedRate - Math.max(0, left)) > tolerance) {
                violations.add(id + " reports a surplus of " + reportedRate + " but " + left + " is left over");
            }
            if (reported != null) {
                expectedFlows.merge(new Flow(new SurplusNode(id), id, false), reportedRate, Double::sum);
                double points = item.filter(Item::sinkable).map(i -> reportedRate * i.sinkPoints()).orElse(0.0);
                if (Math.abs(reported.sinkPointsPerMinute() - points) > tolerance(points)) {
                    violations.add(id + " reports " + reported.sinkPointsPerMinute() + " sink points/min, expected " + points);
                }
                sinkPoints += points;
            }
        }
        plan.surplus().keySet().stream().filter(id -> !items.contains(id))
                .forEach(id -> violations.add("surplus on " + id + ", which is not a catalog item"));

        if (Math.abs(plan.sinkPointsPerMinute() - sinkPoints) > tolerance(sinkPoints)) {
            violations.add("total sink points " + plan.sinkPointsPerMinute() + " differ from " + sinkPoints);
        }
        PlanPower reported = plan.power();
        if (Math.abs(reported.atFullClock().minMW() - minPower) > tolerance(minPower)
                || Math.abs(reported.atFullClock().maxMW() - maxPower) > tolerance(maxPower)) {
            violations.add("full-clock power " + reported.atFullClock() + " differs from [" + minPower + ", " + maxPower
                    + "]");
        }
        if (Math.abs(reported.clocked().minMW() - clockedMin) > tolerance(clockedMin)
                || Math.abs(reported.clocked().maxMW() - clockedMax) > tolerance(clockedMax)) {
            violations.add("total clocked power " + reported.clocked() + " differs from [" + clockedMin + ", "
                    + clockedMax + "]");
        }
        if (Math.abs(plan.machines() - machines) > tolerance(machines)) {
            violations.add("machines total " + plan.machines() + " differs from " + machines);
        }
        double weighted = 0;
        for (Map.Entry<ItemId, Rate> e : plan.extraction().entrySet()) {
            Rate maximum = request.mapMaxima().get(e.getKey());
            if (maximum != null) {
                weighted += e.getValue().perMinute() / maximum.perMinute() * 1_000_000; // ppm de la carte
            }
        }
        Map<Level, Double> recomputed = Map.of(Criterion.WEIGHTED_RESOURCES, weighted, Criterion.POWER, power,
                Criterion.MACHINES, machines, SurplusPenalty.SURPLUS_PENALTY, penalty);
        checkObjectives(plan, request, anyPenalized, recomputed, violations);
        checkGraph(plan.graph(), expectedFlows, violations);
        return violations;
    }

    /** Niveaux attendus (critères de la demande, puis la pénalité s'il y a un surplus pénalisé) et leurs valeurs. */
    private static void checkObjectives(Plan plan, PlanRequest request, boolean anyPenalized,
                                        Map<Level, Double> recomputed, List<String> violations) {
        List<Level> expected = new ArrayList<>(request.criteria());
        if (anyPenalized) {
            expected.add(SurplusPenalty.SURPLUS_PENALTY);
        }
        List<Level> reported = plan.objectives().stream().map(Objective::level).toList();
        if (!reported.equals(expected)) {
            violations.add("objective levels " + reported + " differ from the expected " + expected);
            return;
        }
        for (Objective objective : plan.objectives()) {
            double value = recomputed.get(objective.level());
            if (!(Math.abs(objective.value() - value) <= tolerance(value))) {
                violations.add("objective " + objective.level() + " is " + objective.value() + ", recomputed " + value);
            }
        }
    }

    /** Débit net par machine à 100 %, recalculé à la main : quantité × 60 / durée du cycle. */
    private static Map<ItemId, Double> perMinute(Recipe recipe) {
        Map<ItemId, Double> net = new LinkedHashMap<>();
        double perCycleToPerMinute = 60.0 / recipe.cycleSeconds();
        for (ItemAmount in : recipe.ingredients()) {
            net.merge(in.item(), -in.quantity() * perCycleToPerMinute, Double::sum);
        }
        for (ItemAmount out : recipe.products()) {
            net.merge(out.item(), out.quantity() * perCycleToPerMinute, Double::sum);
        }
        return net;
    }

    private static void checkRounding(RecipeUsage usage, List<String> violations) {
        double n = usage.machines();
        long rounded = usage.roundedMachines();
        if (rounded < 1 || rounded < n * (1 - TOLERANCE) || rounded - 1 >= n) {
            violations.add(usage.recipe().id() + " has " + rounded + " rounded machines for " + n);
            return;
        }
        // Horloge saisissable (T4) : dans [1 %, 100 %], le débit couvert (⌈n⌉ × x ≥ n × 100, au bruit d'arrondi près) et
        // pas plus d'un pas de 1e-4 % au-dessus, sauf au plancher de 1 %.
        double clock = usage.clockPercent();
        boolean inRange = clock >= RecipeUsage.MIN_CLOCK && clock <= 100;
        boolean covers = rounded * clock >= n * 100 * (1 - CLOCK_COVER);
        double step = 1 / RecipeUsage.CLOCK_STEPS_PER_PERCENT;
        boolean tight = clock == RecipeUsage.MIN_CLOCK || rounded * (clock - step) < n * 100;
        if (!inRange || !covers || !tight) {
            violations.add(usage.recipe().id() + " has a clock of " + clock + " % for " + n + " machines rounded to "
                    + rounded);
        }
    }

    /** Pour chaque nœud et chaque item, les arcs entrants (sortants) somment exactement ce que le plan consomme (produit). */
    private static void checkGraph(FlowGraph graph, Map<Flow, Double> expected, List<String> violations) {
        Map<Flow, Double> actual = new LinkedHashMap<>();
        Set<Node> nodes = Set.copyOf(graph.nodes());
        for (Edge edge : graph.edges()) {
            double rate = edge.rate().perMinute();
            if (!(rate > 0)) {
                violations.add("graph edge " + edge + " has a non-positive rate");
            }
            if (!nodes.contains(edge.from()) || !nodes.contains(edge.to())) {
                violations.add("graph edge " + edge + " links a node absent from the graph");
            }
            actual.merge(new Flow(edge.from(), edge.item(), true), rate, Double::sum);
            actual.merge(new Flow(edge.to(), edge.item(), false), rate, Double::sum);
        }
        Set<Flow> all = new LinkedHashSet<>(expected.keySet());
        all.addAll(actual.keySet());
        for (Flow flow : all) {
            double want = expected.getOrDefault(flow, 0.0);
            double got = actual.getOrDefault(flow, 0.0);
            if (Math.abs(want - got) > tolerance(want)) {
                violations.add("graph " + (flow.out() ? "outflow" : "inflow") + " of " + flow.item() + " at "
                        + flow.node() + " is " + got + ", expected " + want);
            }
        }
    }

    private record Flow(Node node, ItemId item, boolean out) {
    }

    private static double tolerance(double magnitude) {
        return TOLERANCE * Math.max(1, Math.abs(magnitude));
    }
}
