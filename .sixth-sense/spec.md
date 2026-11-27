# Spec — Étape 4 : API REST `copilot-app` (D-17 à D-27)

- Statut : **validée le 2026-11-27**
- Deux PR, dans cet ordre :
  1. `chore/gamedata-jackson3` (tranche A), depuis `master` @ `076bda2` ;
  2. `feat/app-rest` (tranches B1 à B4), depuis `master` une fois la PR A mergée.
- Spec précédente : `.sixth-sense/specs/etape-3-solveur.md`
- Sources :
  - `CONTEXT.md`, section « Application REST » : D-17 à D-27, issues du roundtable du 2026-11-27 ;
  - la maquette `Satisfactory Copilot – Maquette V1.pdf`, vues Graphe et Tableau ;
  - les versions relevées sur Maven Central le 2026-11-27.

## Objectif

Exposer le solveur par une API REST Spring Boot. C'est l'**adaptateur entrant** de l'architecture hexagonale. Le front Angular (hors périmètre) doit pouvoir faire trois choses à partir des réponses :
- remplir le formulaire de la maquette : autocomplétion de l'item, alternatives à cocher ;
- dessiner le **graphe** **et** le **tableau** du plan, sans aucun calcul de son côté ;
- expliquer un objectif impossible.

**Règle d'architecture** : `copilot-domain`, `copilot-solver` et `copilot-gamedata` ne dépendent **jamais** de Spring. Seul `copilot-app` dépend de Spring, et il dépend des trois autres.

## Hors périmètre

- Sécurité, base de données, cache, serveur MCP, front.
- Mode maximiser, choix des critères, plafonds saisis, politique de surplus par item (D-17).
- `allowSurplus` (v2, D-18) et envoi des fichiers Docs par le front (v2, D-24).
- Négociation de langue (`Accept-Language`) (D-27).

## Versions (D-25, relevé Maven Central du 2026-11-27)

| Composant | Version | Remarque |
|---|---|---|
| Spring Boot | 4.2.0 (19/11/2026) | BOM importé dans `copilot-app`, **sans** `spring-boot-starter-parent` |
| springdoc-openapi-starter-webmvc-ui | 3.2.1 | construit sur Boot 4.2.0 ; la branche 2.x ne démarre pas sur Boot 4 |
| Jackson | 3.1.8 (`tools.jackson`) | version gérée par Boot 4.2.0 ; swagger-core 3.0.0 est déjà en Jackson 3 |
| Java | 25 | inchangé |

---

## Tranche A — `copilot-gamedata` passe à Jackson 3 (PR `chore/gamedata-jackson3`)

**But** : n'avoir qu'**un seul** Jackson dans le projet (D-25), sans rien changer au comportement fail-loud de l'adaptateur.

### Changements

- **POM racine** :
  - la propriété `jackson.version` 2.19.2 est remplacée par `jackson.version` 3.1.8, avec un import de `tools.jackson:jackson-bom` dans le `dependencyManagement` ;
  - un commentaire précise que cette version suit celle du BOM Spring Boot et monte avec lui.
- **`copilot-gamedata/pom.xml`** : `tools.jackson.core:jackson-databind` remplace `com.fasterxml.jackson.core:jackson-databind`.
- **Code**, 4 fichiers principaux (`DocsDecoder`, `DocsFile`, `DocsLocalizedName`, `MapMaxima`) et les tests qui utilisent Jackson :
  - Les **annotations** `com.fasterxml.jackson.annotation.*` restent telles quelles : c'est l'artefact partagé de Jackson 3.
  - `com.fasterxml.jackson.databind.*` devient `tools.jackson.databind.*`, et `com.fasterxml.jackson.core.*` devient `tools.jackson.core.*`.
  - Le `ObjectMapper` mutable devient un `JsonMapper.builder()…build()`, qui est immuable :
    - les coercitions vers `Textual` (Integer, Float, Boolean → `Fail`) passent par `withCoercionConfig` ;
    - `FAIL_ON_TRAILING_TOKENS` reste activé **explicitement**, même si c'est devenu le défaut, pour que la garantie soit lisible dans le code ;
    - `JsonParser.Feature.STRICT_DUPLICATE_DETECTION` devient `StreamReadFeature.STRICT_DUPLICATE_DETECTION`.
  - Les exceptions : `JsonProcessingException` devient `JacksonException`, qui n'est plus vérifiée, et `JsonMappingException` devient `DatabindException`. Les blocs `catch (IOException)` qui n'ont plus lieu d'être disparaissent. **Chaque** erreur Jackson reste traduite en `GameDataFormatException`, avec le même contexte `<fichier>: <NativeClass>[<index>] <ClassName>.<champ>`.
  - Les API renommées de `JsonNode` (`fields()` → `properties()`, `asText()` / `textValue()`, etc.) sont adaptées.
- **Garde-fou** : `maven-enforcer-plugin` dans le POM racine, avec une règle `bannedDependencies` qui interdit `com.fasterxml.jackson.core:jackson-databind` et `com.fasterxml.jackson.core:jackson-core`. Elle s'applique à tous les modules, dépendances transitives comprises. Elle n'interdit pas `jackson-annotations`.

### Points de vigilance

Jackson 3 a changé des valeurs par défaut. Pour chacun de ces réglages, on **vérifie** sa valeur en Jackson 3, et on le **fixe explicitement** s'il porte une garantie de l'adaptateur :
- `FAIL_ON_UNKNOWN_PROPERTIES` : les records `Docs*` portent `@JsonIgnoreProperties(ignoreUnknown = true)`, à garder ;
- `FAIL_ON_NULL_FOR_PRIMITIVES` ;
- `FAIL_ON_TRAILING_TOKENS` ;
- la coercition scalaire, la coercition des chaînes vides, `ACCEPT_SINGLE_VALUE_AS_ARRAY` ;
- le décodage UTF-16 LE avec BOM (`DocsFile.decode`) : à revérifier, parce que la détection d'encodage du parseur a pu changer.

### Critères d'acceptation

- `./mvnw -q verify` passe **sans modifier aucune assertion** des tests existants. Si un test doit changer, c'est un changement de comportement : on s'arrête et on en discute.
- Les **messages** d'erreur vérifiés par les tests restent identiques, champ fautif et chemin compris. Seules des parties produites par Jackson lui-même pourraient changer, et chacune doit être justifiée dans la PR.
- `RealGameDataTest` et `RealGameSolverTest` passent avec `SATISFACTORY_DOCS_DIR`, avec les mêmes seuils.
- `./mvnw dependency:tree` ne montre plus aucun `com.fasterxml.jackson.core:jackson-databind`.
- Un test de l'enforcer n'est pas nécessaire. On le vérifie à la main dans la PR : en réintroduisant temporairement Jackson 2, le build doit échouer.

---

## PR `feat/app-rest` — module `copilot-app`

### Architecture (D-26)

```
com.satisfactorycopilot.app
├── CopilotApplication            (@SpringBootApplication)
├── catalog
│   ├── CatalogSource             port : GameCatalog catalog(), Map<ItemId, Rate> mapMaxima()
│   ├── StartupCatalogSource      implémentation v1 : chargement unique au démarrage
│   ├── GameDataProperties        @ConfigurationProperties("copilot.game-data"), @Validated
│   └── GameDataFailureAnalyzer   message de démarrage en français
├── planning
│   ├── PlanningService           requête → PlanRequest ; PlanResult → PlanResponse
│   ├── StepOrder                 ordre des étapes (D-21), fonction pure
│   └── PlanMapper                Plan → PlanResponse (dénormalisation des noms)
└── api
    ├── ItemController            GET /api/items
    ├── AlternateRecipeController GET /api/alternate-recipes
    ├── PlanController            POST /api/plans
    ├── ApiExceptionHandler       @RestControllerAdvice → ProblemDetail (D-22)
    ├── CorsConfig                (D-27)
    └── dto/…                     records de requête et de réponse
```

- `ProductionPlanner` est déclaré comme `@Bean`. Le solveur n'a **aucune** annotation Spring.
- Les contrôleurs ne font que valider (Bean Validation), déléguer et sérialiser.
- Les DTO sont des records propres à l'API. Les types du domaine (`ItemId`, `Rate`…) **ne sont jamais sérialisés directement** : le contrat HTTP ne doit pas bouger quand le domaine bouge.
- Le POM de `copilot-app` contient :
  - le BOM `spring-boot-dependencies` 4.2.0 en import ;
  - `spring-boot-starter-web`, `spring-boot-starter-validation`, `springdoc-openapi-starter-webmvc-ui` 3.2.1 ;
  - `copilot-solver` et `copilot-gamedata` ;
  - en test : `spring-boot-starter-test` et le test-jar de `copilot-gamedata` ;
  - le plugin `spring-boot-maven-plugin`.
- `copilot-gamedata` publie un **test-jar** (`maven-jar-plugin`, goal `test-jar`) qui contient `docs-sample.en-US.json` et `docs-sample.fr.json`.
- **Le nom des fichiers attendus** : `StartupCatalogSource` lit `<docs-dir>/en-US.json` et `<docs-dir>/<locale>.json`. La fixture s'appelle `docs-sample.*.json`. Les tests la copient donc dans un `@TempDir` sous les noms `en-US.json` / `fr.json`. L'autre solution serait de rendre les noms de fichiers configurables ; on ne le fait pas, c'est inutile en v1.

### Configuration (D-24, D-27)

```yaml
copilot:
  game-data:
    docs-dir: ${SATISFACTORY_DOCS_DIR:}
    locale: fr
  cors:
    allowed-origins: http://localhost:4200
springdoc:
  swagger-ui:
    path: /swagger-ui.html
```

### Contrat HTTP

#### `GET /api/items` (D-23)

`200` → `[{ "id": "Desc_Plastic_C", "name": "Plastique", "form": "SOLID" }]`

- Tous les items du catalogue, ressources brutes comprises.
- `form` ∈ `SOLID | LIQUID | GAS`.
- Tri par `name` selon un `Collator` `fr`, puis par `id` en cas d'égalité, pour un ordre total.

#### `GET /api/alternate-recipes` (D-23)

`200` → `[{ "id", "name", "machine": {"id", "name"}, "outputs": [{ "item": {id, name, form}, "ratePerMinute" }] }]`

- Les recettes où `alternate == true` (les recettes synthétiques sont exclues par construction).
- `outputs` donne les débits **pour une machine à 100 %**, dans l'ordre du jeu. `outputs[0]` est le produit principal (D-20).
- Tri par `name` (`Collator` fr), puis par `id`.

#### `POST /api/plans` (D-17)

Requête :

```json
{
  "targets": [{ "itemId": "Desc_Computer_C", "ratePerMinute": 5 }],
  "alternateRecipeIds": ["Recipe_Alternate_Computer_2_C"],
  "tier": 9
}
```

| Champ | Règle | Erreur |
|---|---|---|
| `targets` | obligatoire, non vide, `itemId` sans doublon | 400 `invalid-request` |
| `targets[].itemId` | obligatoire, non blanc | 400 `invalid-request` |
| `targets[].itemId` | présent dans le catalogue | 400 `unknown-reference` |
| `targets[].ratePerMinute` | obligatoire, fini, ≥ 10⁻⁶ (`PlanRequest.MIN_TARGET`). Les messages distinguent « doit être > 0 » de « inférieur au minimum de 10⁻⁶ /min » | 400 `invalid-request` |
| `alternateRecipeIds` | facultatif (absent = `[]`), sans doublon, sans élément nul | 400 `invalid-request` |
| `alternateRecipeIds[]` | recette connue **et** `alternate` | 400 `unknown-reference` |
| `tier` | facultatif (défaut 9), entier dans [0, 9] | 400 `invalid-request` |

Construction de la `PlanRequest` :
- la progression est `Progression.upToTier(catalog, tier)`, à laquelle on ajoute les `unlockedBy` de chaque alternative choisie ;
- les cibles sont `Rate.perMinute(ratePerMinute)` ;
- `mapMaxima` vient de `CatalogSource.mapMaxima()` ;
- tout le reste garde les défauts de `PlanRequest.of` : `FIXED`, `[WEIGHTED_RESOURCES]`, aucun plafond, politique de surplus par défaut (D-18).

Réponse `200` (D-19, D-20, D-21) :

```json
{
  "targets":      [{ "id": "target:Desc_Computer_C", "item": {…}, "ratePerMinute": 5 }],
  "rawResources": [{ "id": "source:Desc_OreCopper_C", "item": {…}, "ratePerMinute": 120 }],
  "byProducts":   [{ "id": "surplus:Desc_X_C", "item": {…}, "ratePerMinute": 10, "sinkPointsPerMinute": 1200 }],
  "steps": [{
    "id": "recipe:Recipe_Plastic_C",
    "recipe":   { "id": "Recipe_Plastic_C", "name": "Plastique", "alternate": false },
    "machine":  { "id": "Build_OilRefinery_C", "name": "Raffinerie" },
    "machines": { "exact": 8.0, "rounded": 8, "clockPercent": 100.0 },
    "powerMW":  { "min": 240.0, "max": 240.0 },
    "inputs":   [{ "item": {…}, "ratePerMinute": 240 }],
    "outputs":  [{ "item": {…}, "ratePerMinute": 160 }, { "item": {…}, "ratePerMinute": 80 }]
  }],
  "edges": [{ "from": "source:Desc_LiquidOil_C", "to": "recipe:Recipe_Plastic_C", "item": "Desc_LiquidOil_C", "ratePerMinute": 240 }],
  "summary": {
    "machines": { "exact": 24.67, "rounded": 26 },
    "powerMW":  { "clocked": { "min": 0, "max": 0 }, "atFullClock": { "min": 0, "max": 0 } },
    "sinkPointsPerMinute": 1200
  }
}
```

D'où vient chaque champ :

| Champ | Source |
|---|---|
| `targets` | `Plan.targets` (λ = 1 sur un plan réussi) |
| `rawResources` | `Plan.extraction`, extraction **> 0** seulement, ordre du plan. L'eau synthétique est une **étape** (recette `Synthetic_WaterExtraction_C`), pas une ressource brute. |
| `byProducts` | `Plan.surplus`, ordre du plan |
| `steps[].machines` | `RecipeUsage.machines` / `roundedMachines` / `clockPercent` |
| `steps[].powerMW` | `RecipeUsage.clockedPower` |
| `steps[].inputs` / `outputs` | ingrédients et produits de la recette, en débits **bruts** (`Rate.fromCycle` × `machines` exactes), ordre du jeu (D-20) |
| `edges` | `Plan.graph.edges`, en traduisant les nœuds en `id` préfixés |
| `summary.machines.exact` / `rounded` | `Plan.machines` / Σ `roundedMachines` |
| `summary.powerMW` | `Plan.power.clocked` / `Plan.power.atFullClock` |
| `summary.sinkPointsPerMinute` | `Plan.sinkPointsPerMinute` |

- Les `id` de nœud sont `recipe:<RecipeId>`, `source:<ItemId>`, `target:<ItemId>` et `surplus:<ItemId>`. Chaque `from` / `to` d'un arc correspond à exactement un élément de `targets`, `rawResources`, `byProducts` ou `steps`. Un test vérifie cet invariant.
- Les **unités** suivent le domaine : pièces/min pour un solide, m³/min pour un fluide. Le front choisit le suffixe d'après `form`.
- Les nombres sont bruts (`double`), sans arrondi d'affichage. Le solveur interdit déjà toute valeur non finie dans un plan.
- **Ordre de `steps` (D-21)**, calculé par la fonction pure `StepOrder` :
  - un parcours en largeur **à rebours des arcs**, depuis tous les nœuds `target:` à la fois ;
  - la distance d'une recette est sa plus courte distance à un objectif (1 = elle alimente directement un objectif). Chaque recette n'est visitée qu'une fois, ce qui garantit la terminaison malgré les cycles ;
  - à distance égale, l'ordre du catalogue ;
  - **précision ajoutée à D-21** : une recette qu'aucun chemin ne relie à un objectif, par exemple une recette qui n'existe que pour absorber un sous-produit vers le Sink, vient **après** toutes les autres, dans l'ordre du catalogue. Le test porte sur un plan de cette forme, construit à la main dans `StepOrder`.

### Erreurs (D-22)

Toutes les erreurs sont en `application/problem+json`, au format RFC 9457 (`ProblemDetail` de Spring). Les `type` sont des URI relatives, `/problems/<code>`, et les `title` et `detail` sont en français.

| Cas | Statut | `type` | Extensions |
|---|---|---|---|
| Corps illisible (JSON malformé, mauvais type) | 400 | `/problems/invalid-request` | `errors: [{field, message}]` |
| Échec de la Bean Validation ou des règles de la requête | 400 | `/problems/invalid-request` | `errors: [{field, message}]`, `field` en chemin JSON (`targets[0].ratePerMinute`) |
| Item ou alternative inconnus, recette non alternative | 400 | `/problems/unknown-reference` | `errors: [{field, message}]` |
| `Infeasible` | 422 | `/problems/infeasible-plan` | `reason` (`UNREACHABLE` \| `LP_INFEASIBLE`), `scale`, `bottlenecks: [{kind, item}]`, `unreachableTargets: [item]`, `missingSources: [item]`, `partialPlan` (schéma de la réponse 200, ou `null` si λ = 0) |
| `Unbounded` (impossible en mode fixe) | 500 | `/problems/internal-error` | aucune. Le cas est journalisé comme une anomalie. |
| `IllegalStateException` ou autre exception imprévue | 500 | `/problems/internal-error` | aucune. Pas de trace, pas de message interne. La pile complète est journalisée côté serveur. |

- Le `detail` d'un 422 est un message français construit par l'API : « Objectif atteignable à 63 % » ou « Objectif inatteignable : aucune recette ne produit Caoutchouc ». **Le `message` anglais du solveur n'est pas renvoyé tel quel**, il est seulement journalisé.
- Une `IllegalArgumentException` du solveur **ne doit pas** arriver : l'API valide en amont tout ce que `PlanRequest` rejetterait. Si elle arrive quand même, c'est un 500 et un bug de l'API.

### CORS et OpenAPI (D-27)

- Le CORS porte sur `/api/**`, avec les origines de `copilot.cors.allowed-origins`, les méthodes `GET`, `POST` et `OPTIONS`, tous les en-têtes, et `allowCredentials = false`.
- Swagger UI est sur `/swagger-ui.html`, la spec sur `/v3/api-docs`.
- Les annotations `@Schema` et `@Operation` documentent :
  - `outputs[0]` = produit principal ;
  - l'ordre de `steps` ;
  - les unités ;
  - les préfixes des `id` ;
  - un exemple de ProblemDetail 400 et un de 422 (`@ApiResponse` avec un exemple).

---

### Tranches de `feat/app-rest`

Chaque tranche est développée en TDD et commitée séparément. Dylan Dog passe **une seule fois**, en fin de fonctionnalité.

#### B1 — Squelette, chargement du catalogue, lectures

- Le module `copilot-app` est déclaré dans le POM racine ; le test-jar de `copilot-gamedata` est publié.
- `GameDataProperties`, `StartupCatalogSource` et `GameDataFailureAnalyzer`.
- Les échecs de démarrage, chacun vérifié par un test (`SpringApplicationBuilder` ou `ApplicationContextRunner`, qui vérifie le message de l'analyseur) :
  - `docs-dir` vide ;
  - dossier absent ;
  - `en-US.json` absent ;
  - `fr.json` absent ;
  - fichier au format invalide (le message cite la `GameDataFormatException`).
- `GET /api/items` et `GET /api/alternate-recipes`, testés en `@WebMvcTest` sur la fixture : tri français, `form`, débits à 100 %, `outputs[0]`.

#### B2 — `POST /api/plans`, cas nominal

- `PlanningService`, `PlanMapper` et `StepOrder`.
- Les tests de `StepOrder` sont des tests unitaires purs :
  - une chaîne linéaire ;
  - un cycle ;
  - deux objectifs ;
  - une recette non reliée à un objectif ;
  - des ex æquo départagés par l'ordre du catalogue.
- Le test `@WebMvcTest` passe par le vrai service et le vrai solveur sur la fixture. Objectif : résidus de pétrole lourd → une étape Raffinerie, du pétrole brut en ressource, du plastique en sous-produit avec ses points. Il vérifie :
  - tous les champs ;
  - l'invariant des arcs ;
  - les débits bruts ;
  - `outputs[0]` ;
  - le `summary`.
- L'alternative choisie est réellement disponible pour le solveur : avec la fixture, `Recipe_Alternate_Plastic_1_C` doit être dans `availableRecipes`. Comme ses ingrédients n'ont pas de source dans la fixture, on teste sa présence au niveau de la `PlanRequest` construite, pas dans un plan.

#### B3 — Erreurs

- `ApiExceptionHandler`. Chaque ligne du tableau des erreurs a son test `@WebMvcTest` :
  - Plastique → 422 `LP_INFEASIBLE`, `scale` 0, `partialPlan` null, goulot `FORBIDDEN_SURPLUS` sur les résidus de pétrole lourd ;
  - Caoutchouc → 422 `UNREACHABLE`, `unreachableTargets` ou `missingSources` renseignés ;
  - 400 pour chaque règle de la requête ;
  - 500 avec un `ProductionPlanner` simulé (`@MockitoBean`) qui lève une `IllegalStateException`, sans fuite de message.
- Un plan partiel (λ > 0) n'est pas atteignable avec la fixture. Il est testé au niveau du mapper, avec un `Infeasible` construit depuis un vrai `Plan` : on prend un plan réussi de la fixture, et on reconstruit son `Infeasible` avec `scale` = 1 et `partial` = ce plan, que l'invariant de `Infeasible` accepte.

#### B4 — CORS, OpenAPI, test de bout en bout

- `CorsConfig` et les annotations OpenAPI.
- Un `@SpringBootTest(webEnvironment = RANDOM_PORT)` sur la fixture copiée dans un `@TempDir`, avec `RestClient` ou `MockMvcTester`. Il vérifie :
  - `GET /api/items` ;
  - le plan faisable de bout en bout ;
  - `/v3/api-docs` répond en 200 et contient `/api/plans` ;
  - la requête préliminaire CORS depuis `http://localhost:4200` est acceptée, celle depuis `http://evil.test` est refusée.
- `CLAUDE.md` gagne une section `copilot-app` (architecture, configuration, commande de lancement `./mvnw -pl copilot-app spring-boot:run`).

### Critères d'acceptation de la fonctionnalité

- `./mvnw -q verify` passe.
- `./mvnw dependency:tree -pl copilot-domain,copilot-solver,copilot-gamedata` ne contient **aucun** `org.springframework`. Une règle `bannedDependencies` de l'enforcer, limitée à ces trois modules, l'impose.
- L'appli démarre sur les vraies données (`SATISFACTORY_DOCS_DIR`), et `POST /api/plans` pour 5 `Desc_Computer_C`/min au palier 9 rend un plan. C'est vérifié à la main dans Swagger UI, et le résultat est noté dans la PR.
- La description de la PR résume la spec, les choix faits et le résultat de la revue Dylan Dog.

## Points tranchés à la validation (2026-11-27)

1. **Propriétés JSON inconnues dans la requête** : **rejetées** (400 `invalid-request`), dans l'esprit fail-loud du projet (D-17).
2. **Précision de D-21** : les recettes non reliées à un objectif viennent en fin de liste, dans l'ordre du catalogue (reportée dans `CONTEXT.md`).
3. **Noms des fichiers dans `docs-dir`** : fixes, `en-US.json` + `<locale>.json` ; les tests copient la fixture sous ces noms (D-24).
