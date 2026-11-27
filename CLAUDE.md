# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project

Satisfactory Copilot: a production planner for the game Satisfactory. It reads the game's own data files and builds a domain model of items, machines and recipes. A linear-programming solver (`copilot-solver`, step 3, being built slice by slice) computes production plans on top of that model. Java 25 multi-module Maven build (ojAlgo 58 is compiled for Java 22+, so the project and the CI moved from 21 to 25). Code comments, Javadoc and messages are written in **French**, so keep new comments in French.

## Commands

Use the Maven wrapper (Maven 3.9.16). `mvn` is not on PATH on this machine. Use `./mvnw` from bash and `.\mvnw.cmd` from PowerShell.

```bash
./mvnw verify                                   # build + all tests
./mvnw -pl copilot-domain test                  # one module
./mvnw -pl copilot-gamedata -am test            # gamedata + the domain module it depends on
./mvnw -pl copilot-domain test -Dtest=RecipeTest                                    # one class
./mvnw -pl copilot-domain test -Dtest='RecipeTest#computes_ingredient_rates_at_full_clock'   # one method
SATISFACTORY_DOCS_DIR=... ./mvnw -pl copilot-app -am spring-boot:run   # API on :8080, Swagger UI on /swagger-ui.html
```

`RealGameDataTest` loads the real installed game data. It is skipped unless `SATISFACTORY_DOCS_DIR` points at the game's `CommunityResources/Docs` folder (which holds `en-US.json` and `fr.json`). Run it after a game patch to catch format changes. Its thresholds (recipe/machine counts) were recorded on the 2026-11-20 game version. `RealGameSolverTest` (in `copilot-solver`) is gated the same way: it plans 10 Computers/min at tier 9 on the real data.

Tests use JUnit 5 + AssertJ, with `snake_case` method names that describe the behavior.

## Workflow
- Ne jamais commencer une implémentation sans une spec validée explicitement par moi.
- Après un roundtable, s'arrêter et attendre mon feu vert.

## Git
- Ne jamais commiter ni pousser sur main.
- Une branche par fonctionnalité, intégrée via une PR GitHub.
- La description de PR résume la spec, les choix faits et le résultat de la code review.
- Ne jamais merger une PR : c'est moi qui merge.

## Coût
- Petite tâche (< 3 fichiers, pas de logique métier) : pas de sous-agents, pas de roundtable, implémentation directe en TDD.
- Lancer Dylan Dog une seule fois à la fin de la fonctionnalité, pas après chaque tâche.
- Ne jamais lire en entier les fichiers Docs.json du jeu (10 Mo) : utiliser les fixtures de test.
- Lancer Maven en mode silencieux (mvn -q verify) et ne montrer que les erreurs.

## Architecture

Hexagonal split, enforced by the module boundaries:

- **`copilot-domain`**: the pure domain model. **Rule: no dependencies except test ones, ever** (stated in both POMs). Immutable records with validation in their compact constructors.
  - `GameCatalog` is the aggregate root. Its constructor rejects duplicate ids, and it rejects any recipe that points to an unknown item or machine, so a catalog that exists is always consistent. It also indexes `recipesProducing(item)`, which includes by-products.
  - Two different quantity types that must not be mixed up: `ItemAmount` is a quantity **per recipe cycle**, and `Rate` is **units per minute** (it can be negative to represent a net balance). `Rate.fromCycle` converts between them. Compare `Rate`s with `isCloseTo` (relative tolerance), not `equals`.
  - Domain units: pieces for solids, **m³** for fluids.
  - `Item.rawResource` marks the items extracted from the map (`FGResourceDescriptor`). They are **not** all free sources for the solver: water also has a synthetic extraction recipe (D-09). `Item.sinkable` says whether an item can go into the AWESOME Sink.
    - The adapter sets both. `sinkable` = solid with sink points > 0, an inference that matches all real items: the game has no sinkable field.
    - `sinkPoints` alone is not a sinkability signal: fluids have points but are never sinkable, and the domain rejects a sinkable fluid.
  - `Schematic` (id, name, `SchematicType` with 8 values, tier ≥ 0, unlocked automated recipes, granted schematics, `event` for FICSMAS, `starting`) is the unit of player progression (D-05). `starting` is set by the adapter (never an event schematic).
    - `tier` only means something for milestones.
    - Progression lives in the domain (S3-3): `Progression` (unlocked schematic ids, `Progression.upToTier(catalog, n)` = milestones ≤ n + tutorials, never events) and `GameCatalog.closure(progression)` (unlocked + starting schematics, closed over `grantedSchematics`, cycle-safe, unknown id → IAE) and `availableRecipes(progression)`, both in catalog order. Real data: 11 / 16 / 46 / 128 automated recipes at tiers 0 / 2 / 5 / 9.
    - Each `Recipe` carries its provenance in `unlockedBy`.
    - `GameCatalog` checks that the provenance is consistent both ways: a schematic lists a recipe exactly when the recipe lists the schematic.
    - It also checks that `alternate` is true exactly when an `ALTERNATE` schematic unlocks the recipe.
  - `Recipe` computes only its intrinsic rates at 100% clock speed. Machine counts, overclocking and recipe choice belong to the future solver, not the domain.
  - Ids (`ItemId`, `MachineId`, `RecipeId`) are the game's language-independent class names, e.g. `Desc_Plastic_C`.

- **`copilot-gamedata`**: the adapter (Jackson 3, `tools.jackson`; Jackson 2 is banned in every module by the `maven-enforcer` rule `un-seul-jackson`, D-25; the `com.fasterxml.jackson.annotation` annotations stay, they are the artifact Jackson 3 shares). `DocsCatalogLoader` turns the game's `Docs/*.json` into a `GameCatalog`. **All knowledge of the game file format stays in this module**:
  - The files are UTF-16 LE with a BOM. `DocsFile.decode` also accepts UTF-8. Files are grouped by `NativeClass`, which is shortened to e.g. `FGRecipe`.
  - Fluids are stored in liters in the files and divided by 1000 to get m³.
  - Production machines are the `FGBuildableManufacturer` and `FGBuildableManufacturerVariablePower` classes. The water extractor (`FGBuildableWaterPump`, see "Synthetic water") is the only other `Machine`; it never appears in `mProducedIn`. `mProducedIn` is a **closed world**. Each name must be one of these machines or one of the known manual buildings in `NON_AUTOMATED_BUILDINGS` (workbenches, build gun); any other name is an error. A recipe made only in manual buildings is dropped. A recipe that lists two different machines is an error.
  - **Two stages.**
    - `DocsDecoder` decodes each game class into a package-private record (`DocsItem`, `DocsMachine`, `DocsRecipe`, `DocsSchematic`, `DocsUnlock`, `DocsLocalizedName`, `DocsWaterPump`, `DocsCustomizationRecipe`). These records keep the game's raw form: numbers stay strings.
    - The decoder also parses the Unreal strings (`mIngredients`, `mProduct`, `mProducedIn`, `mRecipes`, `mSchematics`, `mAllowedResources`), because their format is part of the shape. `DecodedDocs` carries the parsed values (`DecodedRecipe`, `DecodedSchematic`).
    - `DocsCatalogLoader.map(DecodedDocs, names)` maps those already-valid records to the domain. It does no shape validation.
  - **Fail loud, per native class.** The decoder enforces all the shape rules:
    - Each class in `REQUIRED_NATIVE_CLASSES` must be present and non-empty.
    - Required fields use `@JsonProperty(required = true)` + `@JsonSetter(nulls = FAIL)`.
    - A JSON number or boolean where the game writes a string is rejected, because coercion to text is disabled.
    - Optional fields are nullable `String`s **without** `required = true`, because `nulls = FAIL` would also reject an *absent* field. An explicit JSON `null` on them is rejected before binding. The decoder derives the optional fields from these annotations, recursively into lists of records, so there is no list to keep in sync. Only fields that are really absent from some real classes are optional: `mResourceSinkPoints`, unlock `mRecipes` and `mSchematics`, localized `mDisplayName`. Two exceptions are optional at binding but enforced by the decoder where they matter. `mVariablePowerConsumptionConstant/Factor` are required for variable-machine recipes. `DocsRecipe.Header.mProduct` is read early, and parsed only for manual recipes. The localized `ClassName` is a raw `JsonNode`, checked only when the class has a non-blank display name.
    - Lists of records need `contentNulls = FAIL`, otherwise Jackson accepts `[null]`.
    - `mProducedIn` is read first: a manual-only recipe is dropped without requiring its other fields. Its `mProduct` is still parsed fail-loud when present, to find the water extractor's build recipe. An unknown building name is an error (closed world). Likewise, `RF_INVALID` classes only need `mForm`.
    - Decoding errors (shape, required fields, closed world) start with `<file or <memory>>: <NativeClass>[<index>] <ClassName>`. Field errors then add `.<field path>`. Errors in an Unreal string add `.<field path>: <parser message>`. Errors raised later, in the mapping stage (duplicate item, unknown form, non-numeric value, several machines, unknown item in a recipe), only name the `ClassName`.
    - When a new field or native class is read, check its presence in the real files and declare it accordingly.
  - **Schematics are closed worlds**, checked in the decoder:
    - `mType` must be one of the 8 known values (`SCHEMATIC_TYPES`).
    - Each unlock entry's `Class` must be one of the 23 known classes, which fall into three families:
      - the 2 recipe classes (`RECIPE_UNLOCK_CLASSES`) require `mRecipes`;
      - `BP_UnlockSchematic_C` (`SCHEMATIC_UNLOCK_CLASS`) requires `mSchematics`, which must target known schematics. It feeds `Schematic.grantedSchematics`: 130 real links, mostly milestones granting hidden Custom schematics, e.g. 9-1 → 9-1-1, which holds the 19 Converter recipes;
      - the other 20 are ignored.
    - Every unlock target must be a known recipe: automated, manual, or `FGCustomizationRecipe`. 106 real targets are cosmetic. Only automated targets reach the catalog. `FGCustomizationRecipe` is therefore a required native class; without it, a rename would show up as 106 misleading "unknown recipes".
    - `mTechTier` must be a non-negative integer.
    - `mRelevantEvents` must be `""` or `(EV_x,…)`.
  - **Unlock invariant:** every automated recipe read from the game must be unlocked by at least one schematic. This catches a partial loss of unlocks.
  - **Two coarser global guards** remain for whole-format changes that the closed worlds don't see:
    - `EST_Alternate` schematics exist, but no recipe comes out alternate. This happens if hard-drive unlocks are reclassified into a known non-recipe class.
    - `Recipe_Alternate_*` recipes exist, but none is alternate. This happens if `EST_Alternate` is replaced by another known type.
  - When solid items exist, at least one must have sink points. `mResourceSinkPoints` is optional, so a rename would otherwise leave every item at 0, and therefore non-sinkable, without any error.
  - Alternate recipes are the ones unlocked by `FGSchematic` entries with `mType == EST_Alternate`.
  - Items are classes that have an `mForm`. `RF_INVALID` (buildings, vehicles) is skipped, and an unknown form is an error.
  - `UnrealStructParser` parses Unreal-serialized strings with regexes. It **fails loudly** if it parses fewer entries than it finds `ItemClass=` keys, so a format change after a game patch does not silently drop ingredients. Keep this guard.
  - Display names come from `en-US.json` and can be overridden by a localized file such as `fr.json`, falling back to English.
  - `mManufactoringDuration` is misspelled in the game files themselves. Do not "fix" it.
  - Format problems raise `GameDataFormatException`. Domain invariant violations raise `IllegalArgumentException`, and the loader wraps them into `GameDataFormatException` with the game class as context.
  - Tests build Docs.json in memory with the `Docs` test helper. `Docs.load` fills in the missing required native classes with placeholders, and `Docs.loadExactly` does not. The placeholder schematic unlocks the recipes given to the test, because of the unlock invariant. `Docs.schematic(...)` and `Docs.recipeUnlock(...)` build complete schematics. Mapping tests can instead build `DecodedDocs` records by hand, with no placeholders.

**Synthetic water (T5).**
- `FGBuildableWaterPump` is required, and it must contain exactly one class, the Water Extractor. Its `mAllowedResources` must be exactly `Desc_Water_C`.
- The extractor becomes a fixed machine plus the synthetic recipe `Synthetic_WaterExtraction_C`. With real data that recipe gives 120 m³/min at [20, 20] MW. `Recipe.synthetic()` is true, and the domain rejects synthetic + alternate.
- Its provenance is the extractor's own, found through the build recipe whose product is `Desc_X_C` for `Build_X_C` (real data: `Recipe_WaterPump_C`, unlocked by `Schematic_3-1_C`). That schematic lists the synthetic recipe too.
- No build recipe, several build recipes, or a build recipe that nothing unlocks is a format error.
- The synthetic recipe is added after the unlock guards.
- `GameCatalog.freeSources()` gives the raw resources that no synthetic recipe produces. Those are the solver's free sources (12 real ones, water excluded).

**Starting schematic (step 3).** The adapter flags as `starting` the `EST_Custom`, non-event, ungranted schematic that unlocks at least one automated recipe (real: `Schematic_StartingRecipes_C` only; the other ungranted Custom schematics are AWESOME Shop, partner and FICSMAS content with no automated recipe). More than one candidate is a format error ("at most one"); `RealGameDataTest` requires exactly the real one.

**Map maxima (D-08b).** `src/main/resources/map-maxima.json` holds the theoretical map maximum of each free source (all nodes at 250 % clock, sourced from the wiki, survey date 2026-11-21) with its assumptions and sources. `MapMaxima.load()` reads it into `Map<ItemId, Rate>` in file order, fail-loud (non-positive or non-numeric value, duplicate or blank id, trailing JSON, empty table). `RealGameDataTest` checks that its keys are exactly `freeSources()` (R-07).

- **`copilot-solver`**: depends on `copilot-domain` and ojAlgo (58.0.0, MIT, no dependencies); `copilot-gamedata` only in test scope. The caller passes the catalog and the map maxima.
  - `ProductionPlanner.plan(catalog, PlanRequest)` returns a sealed `PlanResult`: `Plan`, `Infeasible` (`UNREACHABLE` from the pre-LP reachability diagnostic, which names the items without source and the targets locked by the progression; `LP_INFEASIBLE`) or `Unbounded`. Any other solver state, a non-finite value or a plan rejected by the verifier is an `IllegalStateException` (a bug, never a result). Invalid requests (unknown item, cap on a non-free source, ALLOWED or PENALIZED on a free source, free source without map maximum, target < 1e-6/min, null entries, empty or duplicated criteria, ε outside [1e-6, 0.5]) are `IllegalArgumentException`.
  - `LpModel`: variables nᵣ ≥ 0 per available recipe, eₛ ∈ [0, cap] per free source (cap defaults to the map maximum), sᵢ ≥ 0 surplus **only** for ALLOWED or PENALIZED items; balance Σ net·n + e − s = target. Each objective level is a separate `Expression` with its coefficients kept for evaluation: `WEIGHTED_RESOURCES` in ppm of the map (Σ e / max × 10⁶), `POWER` (Σ n × min, average or max MW at 100 %, by `PlanRequest.powerBasis`, default `AVERAGE`, T4), `MACHINES` (Σ n), and `SURPLUS_PENALTY` (Σ penalized surplus, pieces and m³ added as-is). Values are read through `Variable`s, never by position.
  - Lexicographic solve (T2, D-03): `PlanRequest.criteria` (ordered, default `[WEIGHTED_RESOURCES]`, no duplicate) and `freezeTolerance` ε ∈ [1e-6, 0.5] (default 1e-6). One LP rebuilt per level; level k is frozen at opt × (1 + ε) + margin, margin = 1e-6 × min(1, smallest target) in the level's unit. `SURPLUS_PENALTY` is added last when an item is PENALIZED, so PENALIZED is a tie-breaker, not a soft cost. A level already ≤ margin on the current solution is not re-solved. A level k > 0 that ends non-optimal is solved again on the same model without ojAlgo's presolve (T6): with a tiny target, the presolve fixed the last recipe at the middle of a range narrower than its tolerance, beyond the freeze. Presolve stays the default, because without it other requests fail.
  - Dust (review of T2): later levels tend to spend the freeze slack on tiny fractions of recipes. (1) After each level, a recipe at 0 whose possible entry within the slack (slack / reduced cost) is below 10⁻³ × the largest machine count is fixed at 0 (exact lexicographic at the default ε; a chosen ε such as 1 % still allows real trade-offs). (2) With ≥ 2 levels, a cleanup pass (T5) forces recipes below 10⁻⁴ × the largest machine count to 0 and replays the whole lexicographic chain **on the plan's support** (recipes at 0 stay at 0, otherwise a new dust replaces the old one). The replay skips a level already ≤ margin, like the main loop, and freezes each level at most at its acceptance limit. The result is kept only if the first level stays within its original freeze bound and every later level within 10⁻³ of its value in the original plan; otherwise the original plan is kept. If removing the dust needs a recipe at 0 in the original plan, the replay is infeasible and the dust stays. Step (1) misses most dust: under degeneracy ojAlgo's reduced gradient is 0 for recipes with a real entry cost. Real data (182 items × 7 criteria orders): leftover dust in 2 of 644 plans at the default ε (Space Elevator Part 4, recipes just under the threshold) and 1 at ε = 1 % (Silica), no exception.
  - Scale λ (T3, D-13/D-14/R-02): `PlanRequest.mode` is `FIXED` (default) or `MAXIMISE` (targets are proportions). When fixed targets are infeasible, or in maximise mode, a separate LP maximises λ with Σ net·n + e − s − target·λ = 0 (λ ≤ 1 in fixed mode). Its variable is λ × the largest target (coefficients in [−1, 0)): with λ itself, a 10⁶/min target gave λ = 0. It is solved **without ojAlgo's presolve**, whose implied-bound tightening moved the dual from the true bottleneck to an unsaturated cap.
    - Bottlenecks (`Bottleneck`, CAP or FORBIDDEN_SURPLUS), from the duals in ojAlgo's convention (change of λ per unit increase of the active limit): a saturated cap whose reduced cost is positive, a balance without surplus variable whose dual is positive (allowing a surplus would raise λ). Catalog order, relative threshold 1e-9. A degenerate optimum names at least one of the tied constraints.
    - The plan at λ: λ_eff = λ* × (1 − 1e-6), then the whole lexicographic pipeline on λ_eff × targets (`PlanRequest.scaled`). If that is infeasible (λ* overestimated when targets span many orders of magnitude, final review), it retries at λ* × (1 − 1e-4), (1 − 1e-2), 0.5, 0.1; the reported λ is the verified plan's, so it may underestimate λ* there. A later level that breaks down numerically even without presolve (`LevelBreakdown`) also moves to the next step (T7); if no step succeeds and one broke down, the last breakdown is raised instead of reporting λ = 0 (`ProductionPlanner.descend`). Outside the ladder (a fixed request at λ = 1) it escapes as is: `LevelBreakdown` is a package-private `IllegalStateException` subclass. In fixed mode, a λ LP that ends UNBOUNDED (ojAlgo wrongly did so with the λ ≤ 1 bound, TurboFuel case) is solved once more without that bound (`LpModel.maxScaleWithoutUnitBound`, `ProductionPlanner.retryWithoutUnitBound`, T8); the bound is redundant there since λ = 1 already failed, and λ is then capped at 1 (`usableScale`). A retry still UNBOUNDED is an `IllegalStateException`. A λ LP that is not optimal (λ = 0 is always feasible, so a numerical breakdown) gives `Infeasible` λ = 0 without bottleneck, never an exception. Fixed mode → `Infeasible(LP_INFEASIBLE, lambda, partial, bottlenecks)`; maximise mode → the `Plan` (`scale` = λ, `bottlenecks`). If λ_eff × the smallest target is below 1e-6/min, nothing is usable: λ = 0 and no plan, bottlenecks still named (`Infeasible` enforces λ = 0 ⇔ no partial plan).
    - `Unbounded` (maximise only; `UNBOUNDED` state, or a guard on the rate λ × the largest target > 1e9/min, not on λ, which depends on the scale of the proportions) names all targets: λ is shared, so it is unbounded only when every target is. Real data: only `Desc_QuantumEnergy_C`.
    - Real-data sweep (182 items, tier 9 + alternates, both modes): no exception, every infeasible request names a bottleneck, and the 91 maxima are confirmed by the lexicographic LP (λ × (1 ± 1e-4) feasible below, infeasible above).
  - Surplus policy (`PlanRules`, shared with the verifier because it is the request's rule): free source → always FORBIDDEN (S3-4, ALLOWED or PENALIZED on one is an `IllegalArgumentException`); otherwise the caller's override, else ALLOWED if sinkable, FORBIDDEN if not.
  - Verifier tolerances: balances 1e-6 × max(1, magnitude), except a missed target, checked at 1e-6 relative + 1e-7 absolute (10 % of the smallest target; an empty plan no longer satisfies a 1e-6/min target; solver noise up to 1.6e-8 seen on real data). `RecipeUsage.roundedMachines` is a `long`; noise just above an integer k (≤ 1e-9 relative) rounds to k.
  - `NetRates.perMachine` is the single net-coefficient helper of the LP and the graph (R-09). `PlanVerifier` deliberately does **not** use it: it recomputes quantity × 60 / cycle from the catalog's recipes (never the ones the plan carries), so a conversion or sign bug shared with the LP is caught (D-16, R-01). It checks targets, caps, surplus policy, availability, finiteness, and everything the plan reports (surplus, sink points, power, machines, rounding, graph conservation, scale and bottlenecks: 0 < λ, λ ≤ 1 in fixed mode, targets = λ × request targets, a CAP on a free source, a FORBIDDEN_SURPLUS on a FORBIDDEN item, no duplicate; not that λ is maximal).
  - `PlanRequest.excludedRecipes` (`withoutRecipes`, default empty) removes recipes from those the progression unlocks; `PlanRequest.availableRecipes(catalog)` is the single source of the usable recipes for the planner and the verifier. An unknown excluded id is an `IllegalArgumentException`.
  - `Plan` carries its effective targets (λ × the request's; λ = `scale`, 1 for a reached fixed plan), recipe usages with the proposal ⌈n⌉ machines at x %, extraction, `Surplus` per item with its sink points, totals and a `FlowGraph` (producers feed consumers pro rata; cycles allowed).
  - `Plan.objectives` lists each level's value in level order; the verifier recomputes the level list and the values (not optimality).
  - Power (T4, W-01/W-02): `Plan.power` is a `PlanPower` with `atFullClock` (the LP's Σ n × [min, max], an upper bound, D-11) and `clocked` (Σ of each `RecipeUsage.clockedPower`). The proposal clock is n / ⌈n⌉ × 100, capped at 100 %, rounded **up** to 4 decimals (the game's precision, so the rate is never missed) and at least 1 % (the game's floor: a tiny recipe runs with a small excess). Clocked power = ⌈n⌉ × P × (x / 100)^1.321928 (`RecipeUsage.CLOCK_EXPONENT`, wiki "Tutorial:Advanced clock speed" and "Clock speed", survey 2026-11-21; 1.6 before 0.7). Applying it to both bounds of a variable-power machine is an **unsourced assumption** (open point in `CONTEXT.md`). The verifier recomputes it with its own formula, checks the clock (in [1, 100], covers n within 2e-9 relative, the noise that rounding absorbs, at most one 1e-4 step above unless at 1 %) and the POWER level in the request's basis. Real data: 92 plans × 3 bases, no exception; the clocked power is 31 % to 99.7 % of the LP's.
  - Known limit: a recipe cycle with no external entry is reported UNREACHABLE although a steady-state LP could run it.

Power lives on the recipe: `Recipe.power()` is a `PowerRange` [min, max] MW at 100% clock, and `average()` is the in-game mean (D-10). `Machine.powerMW` stays the game's nominal value, which is 0 for the 3 variable-power machines.
- For a fixed machine the range is [P, P]. The recipe's own variable fields are ignored, which covers 2 real anomalies.
- For a variable machine (Converter, Particle Accelerator, Quantum Encoder) the range is [`mVariablePowerConsumptionConstant`, constant + `mVariablePowerConsumptionFactor`]. The decoder requires both fields for such recipes.

- **`copilot-app`** (step 4, D-17 to D-27): the inbound REST adapter, Spring Boot 4.2.0 (BOM imported, no `spring-boot-starter-parent`), springdoc 3.2.1. **Only this module may depend on Spring**: the enforcer rule `pas-de-spring` bans every `org.springframework*` groupId, transitive and test scope included, everywhere else; `copilot-app` disables that execution with `<phase>none</phase>` (no property, so `-D` cannot lift the ban). This module runs JUnit 6 (the Boot BOM wins), the others JUnit 5.
  - Packages: `catalog` (port `CatalogSource`, `StartupCatalogSource`, `GameDataProperties`, `GameDataFailureAnalyzer`), `planning` (`PlanningService`, `PlanRequestValidator`, `PlanMapper`, `StepOrder`), `api` (controllers, `ApiExceptionHandler`, `CorsConfig`, `OpenApiConfig`, `dto` records). Domain types are never serialized: DTOs only.
  - Configuration: `copilot.game-data.docs-dir` (default `${SATISFACTORY_DOCS_DIR:}`) holds `en-US.json` + `<locale>.json` (fixed names; `copilot.game-data.locale`, default `fr`). Any loading problem fails startup with a French `FailureAnalyzer` message, no fallback to English. `copilot.cors.allowed-origins` (default `http://localhost:4200`) on `/api/**`, applied by a servlet `CorsFilter` so error responses (415 included) keep the CORS headers.
  - Endpoints: `GET /api/items`, `GET /api/alternate-recipes` (sorted by localized name with a `Collator`, then id), `POST /api/plans` (targets in [1e-6, 1e9]/min, `alternateRecipeIds` whose `unlockedBy` schematics join `Progression.upToTier(tier)`, tier default 9; every other recipe those schematics unlock is removed with `PlanRequest.withoutRecipes`, so only the tier's recipes plus exactly the checked alternates are usable; everything else stays at the solver defaults). MAM research is never unlocked (open point, v2). Unknown JSON properties are rejected.
  - Response: node lists with prefixed ids (`recipe:`, `source:`, `target:`, `surplus:`) and `edges` pointing at them; step rates are raw (rate × exact machines), edges are the net `FlowGraph` flows; `outputs[0]` is the main product; steps are ordered by `StepOrder` (D-21).
  - Errors are `ProblemDetail`s with `type` `/problems/<code>`: 400 `invalid-request` / `unknown-reference` with `errors [{field, message}]`, 422 `infeasible-plan` (French detail built by `PlanMapper`; the solver's English message is only logged), 500 `internal-error` without any detail. Spring MVC's own errors (404, 405, 406, 415) are relabelled to French `/problems/<code>` in `handleExceptionInternal`. The OpenAPI error schemas are the documentation-only records of `ProblemSchemas` (a `ProblemDetail` schema would show a phantom `properties` field). Targets must be in [1e-6, 1e9]/min (above 1e9 the solver's throughput guard would turn a fixed request into a 500).
  - Tests use the gamedata test-jar fixture through `FixtureDocs`, copied under `en-US.json` / `fr.json`. Only `InternalErrorTest` mocks the solver.
