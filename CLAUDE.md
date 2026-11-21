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
  - `Recipe` computes only its intrinsic rates at 100% clock speed. Machine counts, overclocking and recipe choice belong to the future solver, not the domain.
  - Ids (`ItemId`, `MachineId`, `RecipeId`) are the game's language-independent class names, e.g. `Desc_Plastic_C`.

- **`copilot-gamedata`**: the adapter (Jackson). `DocsCatalogLoader` turns the game's `Docs/*.json` into a `GameCatalog`. **All knowledge of the game file format stays in this module**:
  - The files are UTF-16 LE with a BOM. `DocsFile.decode` also accepts UTF-8. Files are grouped by `NativeClass`, which is shortened to e.g. `FGRecipe`.
  - Fluids are stored in liters in the files and divided by 1000 to get m³.
  - Machines are only the `FGBuildableManufacturer` and `FGBuildableManufacturerVariablePower` classes. `mProducedIn` is a **closed world**. Each name must be one of these machines or one of the known manual buildings in `NON_AUTOMATED_BUILDINGS` (workbenches, build gun); any other name is an error. A recipe made only in manual buildings is dropped. A recipe that lists two different machines is an error.
  - **Fail loud, per native class.** Each class in `REQUIRED_NATIVE_CLASSES` must be present and non-empty. Fields of a game class are read only through the loader's accessors:
    - `requiredText` fails if the field is missing (e.g. renamed by a patch) or is not a JSON string.
    - `optionalText` returns `""` when the field is missing. Use it only for fields that are really absent from some real classes: `mResourceSinkPoints`, unlock `mRecipes`, localized `mDisplayName`.
    - `objects` reads an array of objects, e.g. `mUnlocks`.
    - `DocsFile` checks `NativeClass` and the `Classes` entries the same way.
    - Never use `JsonNode.asText()`, `path()` or `forEach` on game data without checking the node type first: they return `""` or iterate nothing, in silence. The only direct uses are `path("Classes")` followed by `isArray()`, and `has("mForm")`, which tells real items apart from the other classes.
    - When a new field or native class is read, check its presence in the real files and add it to these guards.
  - When `EST_Alternate` schematics exist, at least one automated recipe must come out alternate. This global guard catches any change in the unlock format.
  - Alternate recipes are the ones unlocked by `FGSchematic` entries with `mType == EST_Alternate`.
  - Items are classes that have an `mForm`. `RF_INVALID` (buildings, vehicles) is skipped, and an unknown form is an error.
  - `UnrealStructParser` parses Unreal-serialized strings with regexes. It **fails loudly** if it parses fewer entries than it finds `ItemClass=` keys, so a format change after a game patch does not silently drop ingredients. Keep this guard.
  - Display names come from `en-US.json` and can be overridden by a localized file such as `fr.json`, falling back to English.
  - `mManufactoringDuration` is misspelled in the game files themselves. Do not "fix" it.
  - Format problems raise `GameDataFormatException`. Domain invariant violations raise `IllegalArgumentException`, and the loader wraps them into `GameDataFormatException` with the game class as context.
  - Tests build Docs.json in memory with the `Docs` test helper. `Docs.load` fills in the missing required native classes with neutral placeholders, and `Docs.loadExactly` does not.

Variable-power machines currently have `powerMW = 0`. Their recipe-dependent power draw is deliberately not modeled yet.
