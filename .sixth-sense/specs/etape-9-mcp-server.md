# Spec — Étape 9 : serveur MCP, second adaptateur entrant (D-58 à D-65)

- Statut : **validée le 2026-11-28** (points à confirmer : tous acceptés)
- Une PR : `feat/mcp-server`, depuis `master` @ merge de la PR #16.
- Spec précédente : `.sixth-sense/specs/etape-8-docker-split.md`

## Objectif

Une IA (Claude Code, Claude Desktop) peut se servir du solveur à travers trois outils MCP. Elle retrouve un item à partir de son nom, consulte les recettes alternatives, puis calcule un plan. Ce plan peut être :
- en **débit fixe** (« 10 ordinateurs/min ») ;
- en **maximisation** (« combien au plus avec mes ressources ? ») ;
- **sous plafonds saisis** (« j'ai 480 minerais de fer/min »).

Le serveur est un jar lancé par le client en stdio. C'est un **second adaptateur entrant**, à côté du REST. Ni le domaine, ni le solveur, ni `copilot-gamedata`, ni les deux nouveaux modules ne dépendent de Spring.

## Hors périmètre

- MAXIMISE et plafonds saisis dans le REST et le front : une fonctionnalité dédiée viendra plus tard (D-60, point ouvert). `POST /api/plans`, le contrat OpenAPI et `copilot-web` ne changent pas.
- Transport HTTP, image Docker `mcp`, authentification : pistes v2 (D-61, D-65).
- Recherches du MAM : point ouvert v2, inchangé. MCP resources et prompts (D-59).

## Modules

```
copilot-domain ◄── copilot-solver ◄──┐
       ▲                             │
copilot-gamedata ◄───────── copilot-application ◄── copilot-app (Spring, REST)
                                     ▲
                                     └───────────── copilot-mcp (stdio, sans Spring)
```

- **`copilot-application`** (nouveau, Java pur) : il dépend de `domain`, `solver` et `gamedata`. La règle enforcer `pas-de-spring` s'y applique.
- **`copilot-mcp`** (nouveau) : il dépend de `copilot-application`, du SDK MCP Java (`io.modelcontextprotocol.sdk:mcp`) et de `slf4j-simple`. `pas-de-spring` et `un-seul-jackson` s'y appliquent.
- **`copilot-app`** : il dépend de `copilot-application` au lieu de porter la logique lui-même.

## Partie 1 : extraction de `copilot-application` (refactor sans changement de comportement)

**Preuve attendue** : `PlanControllerTest`, `PlanErrorsTest`, `CatalogReadControllersTest`, `InternalErrorTest`, `OpenApiContractTest`, `ProxiedCorsTest`, `ActuatorTest` et `CopilotApplicationTest` passent **sans aucune modification**. Le contrat `openapi.json` reste identique, octet pour octet.

| Classe dans `copilot-application` | Origine | Rôle |
|---|---|---|
| `catalog.CatalogSource` | déplacée de `app.catalog` | port inchangé (catalogue, maxima, langue) |
| `catalog.DocsDirectoryCatalogSource` | logique de `StartupCatalogSource` | construit depuis `(Path docsDir, String locale, Map maxima)`. Mêmes vérifications et mêmes messages français. Les noms de propriété dans les messages (`copilot.game-data.docs-dir`) deviennent des paramètres : le REST passe ses propriétés, le MCP ses variables d'environnement. |
| `catalog.CatalogUnavailableException` | déplacée | inchangée (message et action) |
| `catalog.CatalogQueries` | logique des deux contrôleurs, plus la recherche | liste des items, liste des alternatives (tri `NameOrder`), `searchItems`, alternatives d'un item |
| `catalog.NameOrder` | déplacée de `app.api` | inchangée |
| `planning.PlanQuery` | nouvelle | `targets: List<TargetQuery(itemId, ratePerMinute)>`, `mode` (`FIXED` par défaut), `tier` (nullable, défaut 9), `alternateRecipeIds`, `resourceLimits: List<LimitQuery(itemId, ratePerMinute)>`. Ce sont des types bruts (String, Double), pour que la validation dise ce qui manque. |
| `planning.PlanQueryValidator` | `PlanRequestValidator` | mêmes règles et mêmes chemins (`targets[0].ratePerMinute`), plus `mode` et `resourceLimits` (voir plus bas) |
| `planning.FieldError`, `InvalidPlanQueryException` | `FieldErrorDto`, `InvalidPlanRequestException` | liste champ → message. Le REST les traduit en `FieldErrorDto` et en 400. |
| `planning.PlanningUseCase` | `PlanningService` | `PlanResult plan(PlanQuery)` : il valide, construit la `PlanRequest` (palier, alternatives une à une, exclusions, `withMode`, `withCap` par plafond), appelle le solveur et **renvoie le `PlanResult` tel quel**. |
| `planning.StepOrder` | déplacée | inchangée (D-21) |
| `planning.InfeasibleExplanation` | `PlanMapper.detail` et `unreachableDetail` | texte français d'un `Infeasible`, partagé par le 422 et le MCP. **Ajustement de D-64**, qui laissait ce texte dans `PlanMapper` : le MCP en a besoin mot pour mot (D-63). |

**Ce qui reste dans `copilot-app` :**
- `GameDataProperties` et `GameDataFailureAnalyzer`.
- `StartupCatalogSource`, réduit à une délégation vers `DocsDirectoryCatalogSource`.
- `PlanningService`, réduit à DTO → `PlanQuery` → `PlanningUseCase` → `PlanMapper`. Le `switch` sur `Plan` / `Infeasible` / `Unbounded` reste ici, et `Unbounded` donne toujours une `IllegalStateException` (500), le REST ne pouvant envoyer que `FIXED`.
- `PlanMapper` (sortie inchangée), les contrôleurs, `ApiExceptionHandler`, les DTO et l'OpenAPI.

**Les tests unitaires** de `StepOrderTest`, `NameOrderTest`, `InfeasibleMappingTest` (partie texte) et `StartupCatalogSourceTest` (partie vérifications) passent dans `copilot-application`. Ils sont déplacés, et ne changent que par leurs imports. Les règles de validation sont testées dans `copilot-application` (`PlanQueryValidatorTest`). `PlanningServiceTest` devient `PlanningUseCaseTest`. `RealGameAlternatesTest` passe aussi dans `copilot-application`.

### Nouvelles règles de validation (utilisées seulement par le MCP aujourd'hui)

- `mode` : `FIXED` ou `MAXIMISE`, sinon l'erreur `mode` « doit valoir FIXED ou MAXIMISE ».
- `resourceLimits[i].itemId` :
  - obligatoire et connu ;
  - doit être une **source libre** : sinon « n'est pas une ressource brute plafonnable ». Pour l'eau, le message est « l'eau n'a pas de plafond : son extracteur est une recette (D-09) » ;
  - pas de doublon.
- `resourceLimits[i].ratePerMinute` : obligatoire, fini, dans **[0, 1e9]**. **0 est permis** : il veut dire « je n'ai pas cette ressource ». Au-delà de 1e9, on bute sur le garde-fou de débit du solveur.
- En `MAXIMISE`, les cibles sont des proportions, avec les mêmes bornes [1e-6, 1e9].

## Partie 2 : module `copilot-mcp`

### Démarrage

- `McpMain.main` lit `SATISFACTORY_DOCS_DIR` (obligatoire) et `COPILOT_GAME_DATA_LOCALE` (défaut `fr`), puis construit `DocsDirectoryCatalogSource`. **En cas d'échec**, il écrit le message et l'action en français sur **stderr** et sort avec le code 1, avant toute ouverture du protocole.
- Il démarre `McpServer.sync(StdioServerTransportProvider)`, nommé `satisfactory-copilot`, avec la version du projet et les trois outils. Le spike confirmera les noms exacts de l'API.
- **Logs** : `slf4j-simple` configuré sur `System.err`, au niveau `info`. Aucun `System.out` dans le module, ce que vérifient un test et un `grep` dans la CI.
- **Second catalogue pour la recherche (point 2 à confirmer)** : si la langue n'est pas `en-US`, les noms anglais sont lus une fois de plus avec `DocsCatalogLoader.load(en-US.json)`, et seule une `Map<ItemId, String>` est gardée. Le surcoût de démarrage et de mémoire sera mesuré.

### Outils

Les noms des paramètres sont ceux du DTO REST (D-64). Chaque description est en anglais, langue mieux suivie par les modèles, et dit l'unité, les bornes et le sens du mode (**point 1 à confirmer**).

**`search_items`**
- **Entrée** : `query` (texte, 2 caractères au moins après nettoyage), `limit` (1..50, défaut 20).
- **Recherche** : accents et casse ignorés (NFD, sans diacritiques). La requête est cherchée comme sous-chaîne du nom localisé, du nom anglais et de l'id.
- **Tri des résultats** : correspondance exacte, puis début de mot, puis sous-chaîne. À égalité, `NameOrder`.
- **Sortie** : `items[] {id, name, englishName, form, rawResource, limitable}`, où `limitable` vaut vrai pour une source libre (utilisable dans `resourceLimits`). Une recherche sans résultat est un résultat vide, pas une erreur.

**`list_alternate_recipes`**
- **Entrée** : `itemId` optionnel. Il doit être connu, sinon `isError`.
- **Sortie** : `recipes[] {id, name, machine {id, name}, products[] {id, name}}`, triés par `NameOrder`. Avec un `itemId`, ne restent que les alternatives qui le produisent.

**`plan_production`**
- **Entrée** : `targets[] {itemId, ratePerMinute}`, `mode?`, `tier?`, `alternateRecipeIds?`, `resourceLimits[] {itemId, ratePerMinute}?`. L'`inputSchema` décrit les types et les bornes, mais la validation reste celle de `PlanQueryValidator`.
- **Sortie** (D-63), en `structuredContent`, avec un `outputSchema` et le même JSON en texte :
  - `status` : `OPTIMAL` ou `PARTIAL` ;
  - `mode` ;
  - `scale` ;
  - `targets[] {id, name, ratePerMinute}` : le débit atteint, soit `scale` × la demande ;
  - `bottlenecks[] {kind, id, name}` ;
  - `steps[]` : `recipe {id, name, alternate}`, `machine {id, name}`, `machines`, `proposal {count, clockPercent}`, `inputs[]` et `outputs[] {id, name, ratePerMinute}`, dans l'ordre `StepOrder` ;
  - `rawResources[] {id, name, ratePerMinute, limitPerMinute}` ;
  - `byproducts[] {id, name, ratePerMinute, sinkPointsPerMinute}` ;
  - `summary {powerMW {min, max}, machines, sinkPointsPerMinute}`.
- **Résultats du solveur** :

| Résultat du solveur | Réponse de l'outil |
|---|---|
| `Plan` | `status: OPTIMAL` et `scale` du plan (1 en `FIXED`, le multiple en `MAXIMISE`) |
| `Infeasible` `LP_INFEASIBLE`, λ > 0 | `status: PARTIAL`, avec le plan partiel, `scale` = λ, `bottlenecks` et `message` (`InfeasibleExplanation`) |
| `Unbounded` | `status: UNBOUNDED` sans plan, avec un message français : rien ne limite la production, il faut ajouter un plafond |
| `Infeasible` λ = 0 (`UNREACHABLE` ou rien de productible) | `isError: true` avec `InfeasibleExplanation` |
| `InvalidPlanQueryException` | `isError: true`, avec « Requête invalide » et une ligne par `champ : message` |
| Toute autre exception | `isError: true` avec « Erreur interne du serveur », la trace partant sur stderr |

### Livraison

- `maven-shade-plugin` produit `copilot-mcp/target/copilot-mcp.jar`, avec un `Main-Class` et la fusion des fichiers `META-INF/services`. Le fichier `map-maxima.json` est inclus.
- `.mcp.json` est commité avec l'entrée `angular-cli` existante, plus `satisfactory-copilot` : `{"command": "java", "args": ["-jar", "copilot-mcp/target/copilot-mcp.jar"], "env": {"SATISFACTORY_DOCS_DIR": "${SATISFACTORY_DOCS_DIR}"}}`.
- Documentation : un `copilot-mcp/CLAUDE.md`, la table des modules du `CLAUDE.md` racine, et dans le README une section « Utiliser le solveur depuis une IA » (Claude Code et Claude Desktop, Java 25 sur le PATH, repli sur le chemin absolu de `java`).

## Tests

- **`copilot-application`** : validation (règles actuelles et nouvelles), `PlanningUseCase` sur la fixture (fixe, MAXIMISE, plafond qui donne un plan partiel, plafond à 0, plafond sur l'eau refusé), `CatalogQueries.searchItems` (accents, casse, nom anglais, id, ordre, limite).
- **`copilot-mcp`, unitaires** : traduction `PlanResult` → JSON de l'outil pour chaque ligne du tableau ci-dessus, et schémas des outils.
- **`copilot-mcp`, bout en bout** (`McpStdioEndToEndTest`) : on lance `McpMain` en **sous-processus** (`java -cp` + `java.class.path` du test), avec la fixture copiée en `en-US.json` / `fr.json`, puis on lui parle en JSON-RPC sur ses flux. Le test vérifie :
  - `initialize`, puis `tools/list` (trois outils et leurs schémas) ;
  - un `tools/call` réussi par outil, un `tools/call` invalide et un `PARTIAL` ;
  - **chaque ligne de stdout est un message JSON-RPC valide** (D-61) ;
  - sans `SATISFACTORY_DOCS_DIR`, le code de sortie est 1, stderr est en français et stdout est vide.
- **CI** : `maven.yml` lance déjà `./mvnw verify`, qui couvre les nouveaux modules. On ajoute seulement une étape qui vérifie que `copilot-mcp.jar` est produit.

## Tâches

1. **Spike SDK (D-62)** : module `copilot-mcp` minimal avec un outil `ping`. Vérifier :
   - `dependency:tree`, sans Jackson 2 ni `org.springframework*` ;
   - les deux règles enforcer au vert ;
   - le jar shade lancé depuis Claude Code par `.mcp.json`.

   Noter la version retenue et les noms exacts de l'API. **Si le spike échoue**, je reviens vers toi avant de basculer sur le repli JSON-RPC.
2. **TDD : extraction de `copilot-application`**, classe par classe, avec `./mvnw -q verify` vert et les tests REST inchangés à chaque étape.
3. **TDD : nouvelles règles** (`mode`, `resourceLimits`) et `PlanningUseCase` en MAXIMISE et sous plafonds.
4. **TDD : `CatalogQueries.searchItems`**, puis mesure du second chargement anglais.
5. **TDD : les trois outils MCP** et la traduction des résultats.
6. **Bout en bout** stdio, livraison (shade, `.mcp.json`) et essai réel depuis Claude Code sur les vraies données : « combien d'ordinateurs avec 480 de fer et 240 de cuivre ? ».
7. **Docs et revue** : `CLAUDE.md` (racine et modules), README, points ouverts, Dylan Dog une fois sur le diff complet, PR.

## Résultat du spike (tâche 1, 2026-11-28)

- **SDK `io.modelcontextprotocol.sdk:mcp` 2.2.0** : `mcp-core` + `mcp-json-jackson3`. Sa validation de schémas (`com.networknt:json-schema-validator` 3.0.8) passe aussi par Jackson 3. Le BOM aligne Jackson sur 3.1.8. Seul `com.fasterxml.jackson.core:jackson-annotations` 2.21 arrive, et il est autorisé par D-25. Aucun `org.springframework*`. `un-seul-jackson` et `pas-de-spring` passent, et `./mvnw -q verify` est vert.
- **`reactor-core`** arrive en 3.9.0-RC1 : il est épinglé sur la 3.9.0 finale dans `copilot-mcp/pom.xml`.
- **API retenue** :
  - `McpServer.sync(new StdioServerTransportProvider(McpJsonDefaults.getMapper()))` ;
  - `serverInfo`, `capabilities(ServerCapabilities.builder().tools(false))` ;
  - `SyncToolSpecification.builder().tool(Tool).callHandler(...)` ;
  - `CallToolResult.builder().addTextContent(...).structuredContent(...).isError(...)` ;
  - `Tool.builder().inputSchema(Map)` et `.outputSchema(Map)`.

  Le constructeur `StdioServerTransportProvider(mapper, InputStream, OutputStream)` existe aussi.
- **Jar shade** de 6,9 Mo. Le dialogue `initialize` → `tools/list` → `tools/call ping` fonctionne en stdio. stdout ne porte que du JSON-RPC, et les logs de `slf4j-simple` partent sur stderr.
- **À corriger dans la tâche 6** : le processus ne s'arrête pas quand stdin se ferme. `main` attend indéfiniment, et il doit sortir à la fin de stdin.
- **Java 25 sur le PATH** (25.0.4.1, le même JDK que Maven) : le risque de D-65 est levé.
- **Claude Code** : `claude mcp list` voit `satisfactory-copilot` en « Pending approval ». L'approbation revient à l'utilisateur.

## Points à confirmer à la validation

1. **Descriptions des outils en anglais**, alors que les noms et les messages restent en français. Les modèles suivent mieux des descriptions anglaises, mais cela fait exception à la règle « textes en français » du CLAUDE.md. Variante : tout en français.
2. **Recherche dans les deux langues** : il faut un second chargement de `en-US.json` au démarrage, car `Item` ne porte qu'un nom localisé. Le coût est estimé à moins d'une seconde, à mesurer. Variante : chercher seulement dans la langue configurée et par id.
3. **Ajustement de D-64** : le texte français d'un `Infeasible` passe aussi dans `copilot-application` (`InfeasibleExplanation`), pour que le MCP et le 422 disent la même chose.
4. **Plafond à 0 permis** (« je n'ai pas cette ressource »), comme l'accepte déjà le solveur.
