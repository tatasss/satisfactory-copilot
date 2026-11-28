# copilot-application

Règles propres aux cas d'usage partagés (D-58, D-64). Les règles générales sont dans le [CLAUDE.md racine](../CLAUDE.md). Ce module est consommé par [copilot-app](../copilot-app/CLAUDE.md) (REST) et [copilot-mcp](../copilot-mcp/CLAUDE.md) (MCP) : toute évolution d'une règle ou d'un message s'y voit dans les deux.

## Commandes

```bash
./mvnw -q -pl copilot-application -am test
```

## Cas d'usage

Plain Java: it depends on `copilot-domain`, `copilot-solver` and `copilot-gamedata`, and the enforcer rule `pas-de-spring` applies. It knows neither HTTP nor MCP: each inbound adapter maps its own input to these types and the solver's result to its own output.
- `catalog`:
  - `CatalogSource` (the port: catalog, map maxima, locale).
  - `DocsDirectoryCatalogSource`, which loads `<dir>/en-US.json` and `<dir>/<locale>.json` once and fails with a French `CatalogUnavailableException`. Its messages name the adapter's own setting through `Settings`: the setting's name, the same name preceded by its feminine kind (« propriété … », « variable d'environnement … »), and the fix for the directory and for the language.
  - `CatalogQueries`: item list and alternate list sorted by `NameOrder`, alternates filtered on a product, `resources()` (free sources in catalog order with their map maximum, D-74), and `searchItems`. The search ignores accents and case, matches the localized name, the English name and the id, and ranks exact matches, then word starts, then substrings. The query needs at least 2 characters and the limit must be in 1..50. Bad parameters raise `InvalidCatalogQueryException` with « paramètre : message ».
- `planning`:
  - `PlanQuery`: raw types and `null` allowed. Its fields are `targets`, `alternateRecipeIds`, `tier`, `mode` (`FIXED` / `MAXIMISE`) and `resourceLimits`; the 3-argument constructor is a fixed-mode request without limits; the REST and MCP adapters both pass all five fields (D-71).
  - `PlanQueryValidator` checks the D-17 rules plus `mode`, and limits in [0, 1e6] (D-75: near 1e9 the solver noise fails its own verification, a 500). A limit of 0 means "none of that resource". Limits apply to free sources only, with a dedicated message for water (D-09).
  - `InvalidPlanQueryException` carries a `Kind` (`INVALID_REQUEST` / `UNKNOWN_REFERENCE`) and `FieldError`s whose paths are those of the REST contract.
  - `PlanningUseCase.plan` validates, builds the `PlanRequest` and returns the solver's `PlanResult` as is. The request is built from the tier, the alternates checked one by one, the exclusions, `withMode`, and `withCap` per limit; the map maxima stay the rarity weights.
  - `InfeasibleExplanation` and `UnboundedExplanation` are the French texts of an `Infeasible` and an `Unbounded`, shared by the REST 422 and MCP. `StepOrder` gives the order of the steps (D-21).
- Tests use `FixtureCatalog` (the gamedata fixture under `en-US.json` / `fr.json`), published in this module's test-jar for `copilot-mcp`.
