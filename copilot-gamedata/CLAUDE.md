# copilot-gamedata

Règles propres à l'adaptateur des fichiers du jeu. Les règles générales sont dans le [CLAUDE.md racine](../CLAUDE.md).

**Ne jamais lire en entier les fichiers Docs.json du jeu (10 Mo) : utiliser les fixtures de test.**

## Commandes

```bash
./mvnw -q -pl copilot-gamedata -am test
SATISFACTORY_DOCS_DIR=... ./mvnw -q -pl copilot-gamedata -am test -Dtest=RealGameDataTest
```

`RealGameDataTest` charge les vraies données installées du jeu. Il est ignoré sauf si `SATISFACTORY_DOCS_DIR` pointe vers le dossier `CommunityResources/Docs` du jeu (qui contient `en-US.json` et `fr.json`). Le lancer après un patch du jeu pour détecter les changements de format. Ses seuils (nombres de recettes et de machines) ont été relevés sur la version du jeu du 2026-11-20.

## Adaptateur

The adapter (Jackson 3, `tools.jackson`; Jackson 2 is banned in every module by the `maven-enforcer` rule `un-seul-jackson`, D-25; the `com.fasterxml.jackson.annotation` annotations stay, they are the artifact Jackson 3 shares). `DocsCatalogLoader` turns the game's `Docs/*.json` into a `GameCatalog`. **All knowledge of the game file format stays in this module**:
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
