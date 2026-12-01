# copilot-mcp

Règles propres au serveur MCP, second adaptateur entrant (D-58 à D-65). Les règles générales sont dans le [CLAUDE.md racine](../CLAUDE.md), les cas d'usage dans [copilot-application](../copilot-application/CLAUDE.md).

## Commandes

```bash
./mvnw -q -pl copilot-mcp -am test
./mvnw -q -pl copilot-mcp -am package -DskipTests   # copilot-mcp/target/copilot-mcp.jar
SATISFACTORY_DOCS_DIR=... java -jar copilot-mcp/target/copilot-mcp.jar   # parle MCP sur stdin / stdout
```

## Serveur MCP

- **SDK**: official MCP Java SDK `io.modelcontextprotocol.sdk:mcp` 2.2.0, which is `mcp-core` plus `mcp-json-jackson3`. Its JSON schema validator also uses Jackson 3, and `reactor-core` is pinned to 3.9.0 (the SDK pulls an RC). No Spring, no Jackson 2: both enforcer rules apply.
- **Transport**: stdio only (D-61). `McpMain` reads `SATISFACTORY_DOCS_DIR` (required) and `COPILOT_GAME_DATA_LOCALE` (default `fr`, a language tag, blank = default; its file is found ignoring case, D-113).
  - On a loading failure it writes the French message and fix on stderr and exits with code 1, before opening the protocol. Any other `RuntimeException` at startup gets a generic French message and fix, then its stack trace (D-111); `run` takes the tools factory so `McpMainTest` can make it fail.
  - When the language is not `en-US`, `en-US.json` is loaded a second time for the English names used by the search (≈ +0.1 s; the whole startup takes about 1 s on the real data).
  - The process exits with code 0 when the client closes stdin.
- **stdout is the protocol**: nothing else may write there.
  - Logs go through `slf4j-simple` to stderr (`simplelogger.properties`), and stderr is forced to UTF-8.
  - `maven.yml` fails on any `System.out.` in `src/main` of `copilot-mcp` and of every module the server embeds (`copilot-application`, `copilot-solver`, `copilot-gamedata`, `copilot-domain`, D-129), and `McpStdioEndToEndTest` checks that every stdout line is JSON-RPC.
- **Tools**: they live in `copilot-application` (`application.tools`, D-129: `ToolCatalog` for names, English descriptions and schemas, `CopilotTools` for the code, both SDK-free and unit-tested there). `ToolDefinitions` only changes the format of each `ToolDefinition` for the SDK, never its content (`ToolDefinitionsTest` checks it); variants of a tool are made by the catalog (D-129). The tools are `search_items(query, limit?)`, `list_alternate_recipes(itemId?)`, `list_mam_research()` (offered MAM research grouped by tree, with the recipes each unlocks, D-95) and `plan_production(targets, mode?, tier?, alternateRecipeIds?, resourceLimits?, mamResearchIds?)`. The parameter names are those of the REST DTO (D-64).
  - All tools are annotated read-only and idempotent.
  - The SDK's own input validation is turned off (`validateToolInputs(false)`). The `inputSchema`s only describe the tools to the model. `Arguments` (types, unknown arguments) and `PlanQueryValidator` / `CatalogQueries` (rules) validate the arguments, and every error names its field in French (`McpStdioEndToEndTest` checks `tier: 10` and a string rate).
- **Results** (D-63): JSON in `structuredContent` (each tool declares an `outputSchema`) and the same JSON as text. `plan_production` returns:
  - `status` (`OPTIMAL` / `PARTIAL` / `UNBOUNDED`), `mode` and `scale`, plus `message` for `PARTIAL` and `UNBOUNDED`;
  - `targets` (reached rates), `bottlenecks`;
  - `steps`, in `StepOrder` order, each with recipe, machine, `machines`, the `proposal` {count, clockPercent}, and raw `inputs` / `outputs`;
  - `rawResources`, with the limit in force: the entered one, else the map maximum;
  - `byproducts` and `summary` (clocked power, machines, `machinesAtProposal`, sink points).

  Errors are text with `isError`:
  - « Requête invalide » or « Référence inconnue », followed by one `- champ : message` line per field;
  - « Plan impossible : » followed by `PlanningUseCase.explain(query, infeasible).text()`, when λ = 0, plus a last line « mamResearchIds à ajouter : … » when MAM research would unlock the target (D-112). The `PARTIAL` message uses the same `explain`.
  - « Erreur interne du serveur. », with the stack trace on stderr; `guarded` also turns a `StackOverflowError` or an `OutOfMemoryError` into it (D-111).
- **Delivery**: `maven-shade-plugin` builds `copilot-mcp.jar` (`Main-Class`, `Multi-Release: true`, merged `META-INF/services` and Apache licence/notice files). `.mcp.json` at the root declares it for Claude Code, with `${SATISFACTORY_DOCS_DIR}` taken from the user's environment. **On Windows, a running server locks its jar**: while a Claude Code session has the server running, `package`, `verify` and `clean` cannot overwrite or delete `target/copilot-mcp.jar`. Disable the server with `/mcp` (or close the session) before building.
- **Tests**: `CopilotToolsTest` and `ToolCatalogTest` are in `copilot-application`. `ToolDefinitionsTest` runs on the fixture (`FixtureCatalog` from the copilot-application test-jar). `McpStdioEndToEndTest` launches `McpMain` as a subprocess on the test classpath and checks initialize, tools/list, each tool, stdout cleanliness, the exit when stdin closes, and the missing-variable failure.
