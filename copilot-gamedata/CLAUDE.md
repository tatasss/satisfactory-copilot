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
- Production machines are the `FGBuildableManufacturer` and `FGBuildableManufacturerVariablePower` classes. The water extractor (`FGBuildableWaterPump`, see [docs/gamedata/eau.md](../docs/gamedata/eau.md)) is the only other `Machine`; it never appears in `mProducedIn`. Buildings **without a recipe** are also loaded as `Machine` for the factory dashboard (D-114, D-124): `FGBuildableResourceExtractor`, `FGBuildableFrackingExtractor`, `FGBuildableFrackingActivator` and `FGBuildablePipelinePump` with their `mPowerConsumption`, `FGBuildableGeneratorFuel`, `FGBuildableGeneratorNuclear` and `FGBuildableGeneratorGeoThermal` with `powerMW` = 0 (`DocsDecoder.otherMachines`). These native classes are optional (absent means nothing loaded) and, like the water extractor, never appear in `mProducedIn`. `mProducedIn` is a **closed world**. Each name must be one of these machines or one of the known manual buildings in `NON_AUTOMATED_BUILDINGS` (workbenches, build gun); any other name is an error. A recipe made only in manual buildings is dropped. A recipe that lists two different machines is an error.
- **Two stages.**
  - `DocsDecoder` decodes each game class into a package-private record (`DocsItem`, `DocsMachine`, `DocsRecipe`, `DocsSchematic`, `DocsUnlock`, `DocsLocalizedName`, `DocsWaterPump`, `DocsCustomizationRecipe`). These records keep the game's raw form: numbers stay strings.
  - The decoder also parses the Unreal strings (`mIngredients`, `mProduct`, `mProducedIn`, `mRecipes`, `mSchematics`, `mAllowedResources`), because their format is part of the shape. `DecodedDocs` carries the parsed values (`DecodedRecipe`, `DecodedSchematic`).
  - `DocsCatalogLoader.map(DecodedDocs, names)` maps those already-valid records to the domain. It does no shape validation.
- **Décodeur** : échec bruyant par classe native, schematics en mondes clos, invariant de déblocage et gardes globales. À lire avant de toucher à `DocsDecoder`, aux annotations des records `Docs*`, aux listes fermées (`SCHEMATIC_TYPES`, classes de déblocage) ou à un message d'erreur de format, et avant de lire un nouveau champ ou une nouvelle classe : [docs/gamedata/decodeur.md](../docs/gamedata/decodeur.md).
- When solid items exist, at least one must have sink points. `mResourceSinkPoints` is optional, so a rename would otherwise leave every item at 0, and therefore non-sinkable, without any error.
- Alternate recipes are the ones unlocked by `FGSchematic` entries with `mType == EST_Alternate`.
- Items are classes that have an `mForm`. `RF_INVALID` (buildings, vehicles) is skipped, and an unknown form is an error.
- `UnrealStructParser` parses Unreal-serialized strings with regexes. It **fails loudly** if it parses fewer entries than it finds `ItemClass=` keys, so a format change after a game patch does not silently drop ingredients. Keep this guard.
- Display names come from `en-US.json` and can be overridden by a localized file such as `fr.json`, falling back to English.
- `mManufactoringDuration` is misspelled in the game files themselves. Do not "fix" it.
- Format problems raise `GameDataFormatException`. Domain invariant violations raise `IllegalArgumentException`, and the loader wraps them into `GameDataFormatException` with the game class as context.
- Tests build Docs.json in memory with the `Docs` test helper. `Docs.load` fills in the missing required native classes with placeholders, and `Docs.loadExactly` does not. The placeholder schematic unlocks the recipes given to the test, because of the unlock invariant. `Docs.schematic(...)` and `Docs.recipeUnlock(...)` build complete schematics. Mapping tests can instead build `DecodedDocs` records by hand, with no placeholders.

**Eau synthétique (T5)** : extracteur d'eau et recette `Synthetic_WaterExtraction_C`, voir [docs/gamedata/eau.md](../docs/gamedata/eau.md).

**Starting schematic (step 3).** The adapter flags as `starting` the `EST_Custom`, non-event, ungranted schematic that unlocks at least one automated recipe (real: `Schematic_StartingRecipes_C` only; the other ungranted Custom schematics are AWESOME Shop, partner and FICSMAS content with no automated recipe). More than one candidate is a format error ("at most one"); `RealGameDataTest` requires exactly the real one.

**Map maxima (D-08b).** `src/main/resources/map-maxima.json` holds the theoretical map maximum of each free source (all nodes at 250 % clock, sourced from the wiki, survey date 2026-11-21) with its assumptions and sources. `MapMaxima.load()` reads it into `Map<ItemId, Rate>` in file order, fail-loud (non-positive or non-numeric value, duplicate or blank id, trailing JSON, empty table). `RealGameDataTest` checks that its keys are exactly `freeSources()` (R-07).
