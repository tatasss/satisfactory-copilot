# copilot-solver

Règles propres au solveur LP. Les règles générales sont dans le [CLAUDE.md racine](../CLAUDE.md). Les décisions D-xx et risques R-xx cités sont détaillés dans [docs/decisions/](../docs/decisions/README.md) et [docs/premortem-solveur.md](../docs/premortem-solveur.md).

## Commandes

```bash
./mvnw -q -pl copilot-solver -am test
SATISFACTORY_DOCS_DIR=... ./mvnw -q -pl copilot-solver -am test -Dtest=RealGameSolverTest
```

`RealGameSolverTest` est conditionné comme `RealGameDataTest` : il planifie 10 Computers/min au tier 9 sur les vraies données.

## Solveur

It depends on `copilot-domain` and ojAlgo (58.0.0, MIT, no dependencies); `copilot-gamedata` only in test scope. The caller passes the catalog and the map maxima.
- `ProductionPlanner.plan(catalog, PlanRequest)` returns a sealed `PlanResult`: `Plan`, `Infeasible` (`UNREACHABLE` from the pre-LP reachability diagnostic, which names the items without source and the targets locked by the progression; `LP_INFEASIBLE`) or `Unbounded`. Any other solver state, a non-finite value or a plan rejected by the verifier is an `IllegalStateException` (a bug, never a result). A solver state is tested with `isOptimal()`, never `== OPTIMAL`: ojAlgo also returns `DISTINCT` when its presolve settles every variable. Invalid requests (unknown item, cap on a non-free source, ALLOWED or PENALIZED on a free source, free source without map maximum, target < 1e-6/min, null entries, empty or duplicated criteria, ε outside [1e-6, 0.5]) are `IllegalArgumentException`.
- `LpModel`: variables nᵣ ≥ 0 per available recipe, eₛ ∈ [0, cap] per free source (cap defaults to the map maximum), sᵢ ≥ 0 surplus **only** for ALLOWED or PENALIZED items; balance Σ net·n + e − s = target. Each objective level is a separate `Expression` with its coefficients kept for evaluation: `WEIGHTED_RESOURCES` in ppm of the map (Σ e / max × 10⁶), `POWER` (Σ n × min, average or max MW at 100 %, by `PlanRequest.powerBasis`, default `AVERAGE`, T4), `MACHINES` (Σ n), and `SURPLUS_PENALTY` (Σ penalized surplus, pieces and m³ added as-is). Values are read through `Variable`s, never by position.
- Résolution lexicographique et poussière (T2, D-03) : [docs/solver/lexicographique.md](../docs/solver/lexicographique.md). À lire avant de toucher à `ProductionPlanner`, `LpModel`, `PlanRequest.criteria` ou `freezeTolerance`, ou pour une rupture numérique : c'est le cœur de chaque calcul.
- Échelle λ et mode `MAXIMISE` (T3, D-13, D-14, R-02), goulots, `Unbounded`, nouvelle tentative sans presolve : [docs/solver/maximise.md](../docs/solver/maximise.md). À lire avant de toucher à `ProductionPlanner`, `PlanRequest.mode`, `Bottleneck` ou au traitement d'une rupture de niveau.
- Surplus policy (`PlanRules`, shared with the verifier because it is the request's rule): free source → always FORBIDDEN (S3-4, ALLOWED or PENALIZED on one is an `IllegalArgumentException`); otherwise the caller's override, else ALLOWED if sinkable, FORBIDDEN if not.
- Verifier tolerances: balances 1e-6 × max(1, magnitude), except a missed target, checked at 1e-6 relative + 1e-7 absolute (10 % of the smallest target; an empty plan no longer satisfies a 1e-6/min target; solver noise up to 1.6e-8 seen on real data). `RecipeUsage.roundedMachines` is a `long`; noise just above an integer k (≤ 1e-9 relative) rounds to k.
- `NetRates.perMachine` is the single net-coefficient helper of the LP and the graph (R-09). `PlanVerifier` deliberately does **not** use it: it recomputes quantity × 60 / cycle from the catalog's recipes (never the ones the plan carries), so a conversion or sign bug shared with the LP is caught (D-16, R-01). It checks targets, caps, surplus policy, availability, finiteness, and everything the plan reports (surplus, sink points, power, machines, rounding, graph conservation, scale and bottlenecks: 0 < λ, λ ≤ 1 in fixed mode, targets = λ × request targets, a CAP on a free source, a FORBIDDEN_SURPLUS on a FORBIDDEN item, no duplicate; not that λ is maximal).
- `PlanRequest.excludedRecipes` (`withoutRecipes`, default empty) removes recipes from those the progression unlocks; `PlanRequest.availableRecipes(catalog)` is the single source of the usable recipes for the planner and the verifier. An unknown excluded id is an `IllegalArgumentException`.
- `Plan` carries its effective targets (λ × the request's; λ = `scale`, 1 for a reached fixed plan), recipe usages with the proposal ⌈n⌉ machines at x %, extraction, `Surplus` per item with its sink points, totals and a `FlowGraph` (producers feed consumers pro rata; cycles allowed).
- `Plan.objectives` lists each level's value in level order; the verifier recomputes the level list and the values (not optimality).
- Puissance du plan, `PlanPower` (T4, W-01, W-02) : [docs/solver/puissance.md](../docs/solver/puissance.md). À lire avant de toucher à `Plan.power` ou aux machines à puissance variable.
- `ProductionPlanner.unreachable(catalog, PlanRequest)` runs only the pre-LP reachability diagnostic (same validation, recipes, free sources and targets as `plan`) and returns the same `UNREACHABLE` `Infeasible`, or empty: cheap trials of progressions without any LP (D-112).
- Known limit: a recipe cycle with no external entry is reported UNREACHABLE although a steady-state LP could run it.

