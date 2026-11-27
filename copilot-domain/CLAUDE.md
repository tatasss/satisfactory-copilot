# copilot-domain

Règles propres au module du modèle de domaine. Les règles générales sont dans le [CLAUDE.md racine](../CLAUDE.md), le glossaire dans [CONTEXT.md](../CONTEXT.md).

## Commandes

```bash
./mvnw -q -pl copilot-domain test
./mvnw -q -pl copilot-domain test -Dtest='RecipeTest#computes_ingredient_rates_at_full_clock'
```

## Modèle

The pure domain model. **Rule: no dependencies except test ones, ever** (stated in both POMs). Immutable records with validation in their compact constructors.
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


## Puissance

Power lives on the recipe: `Recipe.power()` is a `PowerRange` [min, max] MW at 100% clock, and `average()` is the in-game mean (D-10). `Machine.powerMW` stays the game's nominal value, which is 0 for the 3 variable-power machines.
- For a fixed machine the range is [P, P]. The recipe's own variable fields are ignored, which covers 2 real anomalies.
- For a variable machine (Converter, Particle Accelerator, Quantum Encoder) the range is [`mVariablePowerConsumptionConstant`, constant + `mVariablePowerConsumptionFactor`]. The decoder requires both fields for such recipes.

