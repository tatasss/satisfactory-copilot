# copilot-app

Règles propres à l'adaptateur REST (étape 4, D-17 à D-27). Les règles générales sont dans le [CLAUDE.md racine](../CLAUDE.md). Le contrat HTTP de ce module est consommé par [copilot-web](../copilot-web/CLAUDE.md) : toute évolution d'un DTO ou d'une erreur doit y être répercutée.

## Commandes

```bash
./mvnw -q -pl copilot-app -am test
SATISFACTORY_DOCS_DIR=... ./mvnw -pl copilot-app -am spring-boot:run   # API sur :8080, Swagger UI sur /swagger-ui.html
```

## Adaptateur REST

The inbound REST adapter, Spring Boot 4.2.0 (BOM imported, no `spring-boot-starter-parent`), springdoc 3.2.1. **Only this module may depend on Spring**: the enforcer rule `pas-de-spring` bans every `org.springframework*` groupId, transitive and test scope included, everywhere else; `copilot-app` disables that execution with `<phase>none</phase>` (no property, so `-D` cannot lift the ban). This module runs JUnit 6 (the Boot BOM wins), the others JUnit 5.
- Packages: `catalog` (port `CatalogSource`, `StartupCatalogSource`, `GameDataProperties`, `GameDataFailureAnalyzer`), `planning` (`PlanningService`, `PlanRequestValidator`, `PlanMapper`, `StepOrder`), `api` (controllers, `ApiExceptionHandler`, `CorsConfig`, `OpenApiConfig`, `dto` records). `web` (`SpaFallbackConfig`: serves the static front, `index.html` for a path whose last segment has no extension, except under `api`, `actuator`, `v3`, `swagger-ui`, D-52). Domain types are never serialized: DTOs only.
- Actuator (D-53): only `health` is exposed, without details, with the liveness/readiness probes. These are Spring Boot 4 defaults, pinned by `ActuatorTest` rather than repeated in `application.yml`. The Docker image sets an empty CORS list and `server.forward-headers-strategy=native` (D-54, `ProxiedCorsTest`); `application.yml` keeps neither, the dev having no proxy.
- Configuration: `copilot.game-data.docs-dir` (default `${SATISFACTORY_DOCS_DIR:}`) holds `en-US.json` + `<locale>.json` (fixed names; `copilot.game-data.locale`, default `fr`). Any loading problem fails startup with a French `FailureAnalyzer` message, no fallback to English. `copilot.cors.allowed-origins` (default `http://localhost:4200`) on `/api/**`, applied by a servlet `CorsFilter` so error responses (415 included) keep the CORS headers.
- Endpoints: `GET /api/items`, `GET /api/alternate-recipes` (sorted by localized name with a `Collator`, then id), `POST /api/plans` (targets in [1e-6, 1e9]/min, `alternateRecipeIds` whose `unlockedBy` schematics join `Progression.upToTier(tier)`, tier default 9; every other recipe those schematics unlock is removed with `PlanRequest.withoutRecipes`, so only the tier's recipes plus exactly the checked alternates are usable; everything else stays at the solver defaults). MAM research is never unlocked (open point, v2). Unknown JSON properties are rejected.
- Response: node lists with prefixed ids (`recipe:`, `source:`, `target:`, `surplus:`) and `edges` pointing at them; step rates are raw (rate × exact machines), edges are the net `FlowGraph` flows; `outputs[0]` is the main product; steps are ordered by `StepOrder` (D-21).
- Errors are `ProblemDetail`s with `type` `/problems/<code>`: 400 `invalid-request` / `unknown-reference` with `errors [{field, message}]`, 422 `infeasible-plan` (French detail built by `PlanMapper`; the solver's English message is only logged), 500 `internal-error` without any detail. Spring MVC's own errors (404, 405, 406, 415) are relabelled to French `/problems/<code>` in `handleExceptionInternal`. The OpenAPI error schemas are the documentation-only records of `ProblemSchemas` (a `ProblemDetail` schema would show a phantom `properties` field). Targets must be in [1e-6, 1e9]/min (above 1e9 the solver's throughput guard would turn a fixed request into a 500).
- Tests use the gamedata test-jar fixture through `FixtureDocs`, copied under `en-US.json` / `fr.json`. Only `InternalErrorTest` mocks the solver.
