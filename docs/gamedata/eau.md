# copilot-gamedata — Eau synthétique (T5)

Règles de `copilot-gamedata` propres à ce sujet, à lire avant d'y toucher. Les règles du module sont dans [copilot-gamedata/CLAUDE.md](../../copilot-gamedata/CLAUDE.md).

**Synthetic water (T5).**
- `FGBuildableWaterPump` is required, and it must contain exactly one class, the Water Extractor. Its `mAllowedResources` must be exactly `Desc_Water_C`.
- The extractor becomes a fixed machine plus the synthetic recipe `Synthetic_WaterExtraction_C`. With real data that recipe gives 120 m³/min at [20, 20] MW. `Recipe.synthetic()` is true, and the domain rejects synthetic + alternate.
- Its provenance is the extractor's own, found through the build recipe whose product is `Desc_X_C` for `Build_X_C` (real data: `Recipe_WaterPump_C`, unlocked by `Schematic_3-1_C`). That schematic lists the synthetic recipe too.
- No build recipe, several build recipes, or a build recipe that nothing unlocks is a format error.
- The synthetic recipe is added after the unlock guards.
- `GameCatalog.freeSources()` gives the raw resources that no synthetic recipe produces. Those are the solver's free sources (12 real ones, water excluded).
