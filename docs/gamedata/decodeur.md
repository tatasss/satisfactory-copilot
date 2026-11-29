# copilot-gamedata — Décodeur : échec bruyant et mondes clos

Règles de `copilot-gamedata` propres à ce sujet, à lire avant d'y toucher. Les règles du module sont dans [copilot-gamedata/CLAUDE.md](../../copilot-gamedata/CLAUDE.md).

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
