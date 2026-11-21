# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project

Satisfactory Copilot: a production planner for the game Satisfactory. It reads the game's own data files and builds a domain model of items, machines and recipes. A solver (planned, not yet written) will work on top of that model. Java 21 multi-module Maven build. Code comments, Javadoc and messages are written in **French**, so keep new comments in French.

## Commands

Use the Maven wrapper (Maven 3.9.16). `mvn` is not on PATH on this machine. Use `./mvnw` from bash and `.\mvnw.cmd` from PowerShell.

```bash
./mvnw verify                                   # build + all tests
./mvnw -pl copilot-domain test                  # one module
./mvnw -pl copilot-gamedata -am test            # gamedata + the domain module it depends on
./mvnw -pl copilot-domain test -Dtest=RecipeTest                                    # one class
./mvnw -pl copilot-domain test -Dtest='RecipeTest#computes_ingredient_rates_at_full_clock'   # one method
```

`RealGameDataTest` loads the real installed game data. It is skipped unless `SATISFACTORY_DOCS_DIR` points at the game's `CommunityResources/Docs` folder (which holds `en-US.json` and `fr.json`). Run it after a game patch to catch format changes. Its thresholds (recipe/machine counts) were recorded on the 2026-11-20 game version.

Tests use JUnit 5 + AssertJ, with `snake_case` method names that describe the behavior.

## Workflow
- Ne jamais commencer une implémentation sans une spec validée explicitement par moi.
- Après un roundtable, s'arrêter et attendre mon feu vert.

## Git
- Ne jamais commiter ni pousser sur main.
- Une branche par fonctionnalité, intégrée via une PR GitHub.
- La description de PR résume la spec, les choix faits et le résultat de la code review.
- Ne jamais merger une PR : c'est moi qui merge.

## Architecture

Hexagonal split, enforced by the module boundaries:

- **`copilot-domain`**: the pure domain model. **Rule: no dependencies except test ones, ever** (stated in both POMs). Immutable records with validation in their compact constructors.
  - `GameCatalog` is the aggregate root. Its constructor rejects duplicate ids, and it rejects any recipe that points to an unknown item or machine, so a catalog that exists is always consistent. It also indexes `recipesProducing(item)`, which includes by-products.
  - Two different quantity types that must not be mixed up: `ItemAmount` is a quantity **per recipe cycle**, and `Rate` is **units per minute** (it can be negative to represent a net balance). `Rate.fromCycle` converts between them. Compare `Rate`s with `isCloseTo` (relative tolerance), not `equals`.
  - Domain units: pieces for solids, **m³** for fluids.
  - `Item.rawResource` marks the items extracted from the map (`FGResourceDescriptor`). They are **not** all free sources for the solver: water also has a synthetic extraction recipe (D-09). `Item.sinkable` says whether an item can go into the AWESOME Sink.
    - The adapter sets both. `sinkable` = solid with sink points > 0, an inference that matches all real items: the game has no sinkable field.
    - `sinkPoints` alone is not a sinkability signal: fluids have points but are never sinkable, and the domain rejects a sinkable fluid.
  - `Recipe` computes only its intrinsic rates at 100% clock speed. Machine counts, overclocking and recipe choice belong to the future solver, not the domain.
  - Ids (`ItemId`, `MachineId`, `RecipeId`) are the game's language-independent class names, e.g. `Desc_Plastic_C`.

- **`copilot-gamedata`**: the adapter (Jackson). `DocsCatalogLoader` turns the game's `Docs/*.json` into a `GameCatalog`. **All knowledge of the game file format stays in this module**:
  - The files are UTF-16 LE with a BOM. `DocsFile.decode` also accepts UTF-8. Files are grouped by `NativeClass`, which is shortened to e.g. `FGRecipe`.
  - Fluids are stored in liters in the files and divided by 1000 to get m³.
  - Machines are only the `FGBuildableManufacturer` and `FGBuildableManufacturerVariablePower` classes. `mProducedIn` is a **closed world**. Each name must be one of these machines or one of the known manual buildings in `NON_AUTOMATED_BUILDINGS` (workbenches, build gun); any other name is an error. A recipe made only in manual buildings is dropped. A recipe that lists two different machines is an error.
  - **Two stages.**
    - `DocsDecoder` decodes each game class into a package-private record (`DocsItem`, `DocsMachine`, `DocsRecipe`, `DocsSchematic`, `DocsUnlock`, `DocsLocalizedName`). These records keep the game's raw form: numbers stay strings.
    - The decoder also parses the Unreal strings (`mIngredients`, `mProduct`, `mProducedIn`, `mRecipes`), because their format is part of the shape. `DecodedDocs` carries the parsed values (`DecodedRecipe`, `DecodedSchematic`).
    - `DocsCatalogLoader.map(DecodedDocs, names)` maps those already-valid records to the domain. It does no shape validation.
  - **Fail loud, per native class.** The decoder enforces all the shape rules:
    - Each class in `REQUIRED_NATIVE_CLASSES` must be present and non-empty.
    - Required fields use `@JsonProperty(required = true)` + `@JsonSetter(nulls = FAIL)`.
    - A JSON number or boolean where the game writes a string is rejected, because coercion to text is disabled.
    - Optional fields are nullable `String`s **without** `required = true`, because `nulls = FAIL` would also reject an *absent* field. An explicit JSON `null` on them is rejected before binding. The decoder derives the optional fields from these annotations, recursively into lists of records, so there is no list to keep in sync. Only fields that are really absent from some real classes are optional: `mResourceSinkPoints`, unlock `mRecipes`, localized `mDisplayName`. The localized `ClassName` is a raw `JsonNode`, checked only when the class has a non-blank display name.
    - Lists of records need `contentNulls = FAIL`, otherwise Jackson accepts `[null]`.
    - `mProducedIn` is read first: a manual-only recipe is dropped without requiring its other fields, and an unknown building name is an error (closed world). Likewise, `RF_INVALID` classes only need `mForm`.
    - Decoding errors (shape, required fields, closed world) start with `<file or <memory>>: <NativeClass>[<index>] <ClassName>`. Field errors then add `.<field path>`. Errors in an Unreal string add `.<field path>: <parser message>`. Errors raised later, in the mapping stage (duplicate item, unknown form, non-numeric value, several machines, unknown item in a recipe), only name the `ClassName`.
    - When a new field or native class is read, check its presence in the real files and declare it accordingly.
  - When `EST_Alternate` schematics exist, at least one automated recipe must come out alternate. This global guard catches any change in the unlock format.
  - When solid items exist, at least one must have sink points. `mResourceSinkPoints` is optional, so a rename would otherwise leave every item at 0, and therefore non-sinkable, without any error.
  - Alternate recipes are the ones unlocked by `FGSchematic` entries with `mType == EST_Alternate`.
  - Items are classes that have an `mForm`. `RF_INVALID` (buildings, vehicles) is skipped, and an unknown form is an error.
  - `UnrealStructParser` parses Unreal-serialized strings with regexes. It **fails loudly** if it parses fewer entries than it finds `ItemClass=` keys, so a format change after a game patch does not silently drop ingredients. Keep this guard.
  - Display names come from `en-US.json` and can be overridden by a localized file such as `fr.json`, falling back to English.
  - `mManufactoringDuration` is misspelled in the game files themselves. Do not "fix" it.
  - Format problems raise `GameDataFormatException`. Domain invariant violations raise `IllegalArgumentException`, and the loader wraps them into `GameDataFormatException` with the game class as context.
  - Tests build Docs.json in memory with the `Docs` test helper. `Docs.load` fills in the missing required native classes with neutral placeholders, and `Docs.loadExactly` does not. Mapping tests can instead build `DecodedDocs` records by hand, with no placeholders.

Variable-power machines currently have `powerMW = 0`. Their recipe-dependent power draw is deliberately not modeled yet.
