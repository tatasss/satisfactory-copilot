# Spec : MAXIMISE et plafonds saisis dans le REST (PR 1 de D-70)

Branche : `feat/rest-maximise`, depuis `master`. Décisions : D-70 à D-74 (CONTEXT.md).

## But

Exposer dans `POST /api/plans` ce que le serveur MCP offre déjà (D-59, D-60) : le mode MAXIMISE et les plafonds saisis (`resourceLimits`). Ajouter un endpoint qui liste les ressources plafonnables, pour le front de la PR 2. Le solveur, `PlanQuery` et `PlanQueryValidator` ne changent pas.

## Contrat

### Requête `POST /api/plans` (D-71)

`PlanRequestDto` reçoit deux champs facultatifs :

| Champ | Type | Absent | Règles (déjà dans `PlanQueryValidator`) |
|---|---|---|---|
| `mode` | `String`, `FIXED` ou `MAXIMISE` | `FIXED` | autre valeur → 400 `mode` |
| `resourceLimits` | `[{itemId, ratePerMinute}]` (`ResourceLimitDto`) | aucun plafond saisi | doublon, débit < 0 ou absent → 400 ; item inconnu ou qui n'est pas une source libre → 400 `unknown-reference` |

- Revue Dylan Dog : un plafond est borné à 1e6 /min au lieu de 1e9 (D-75). Près de 1e9, le solveur échouait à sa propre vérification (500).
- `mode` reste un `String` dans le DTO (avec `allowableValues` pour l'OpenAPI) : une valeur fausse reçoit ainsi le message français du validateur, pas le « valeur illisible » de Jackson.
- En MAXIMISE, `targets[].ratePerMinute` porte une proportion ; la description OpenAPI le dit.
- `PlanningService.toQuery` passe les deux champs à `PlanQuery`. Les chemins d'erreur restent ceux du contrat (`resourceLimits[0].ratePerMinute`).
- `OpenApiConfig.REQUEST_SCHEMAS` reçoit `ResourceLimitDto`.

### Réponse 200 (D-72)

`PlanResponse` reçoit, en tête et toujours présents :

| Champ | Contenu |
|---|---|
| `mode` | `FIXED` ou `MAXIMISE`, celui de la requête après défaut |
| `scale` | λ de `Plan.scale()` : 1 en FIXED atteint, le maximum en MAXIMISE |
| `bottlenecks` | `List<BottleneckDto>` de `Plan.bottlenecks()`, vide en FIXED atteint |

- `BottleneckDto` sort de `InfeasibleDto` pour devenir un DTO de premier niveau, partagé par le 200 et le 422 (même schéma OpenAPI).
- Le `partialPlan` du 422 suit le schéma de la réponse 200, donc il porte aussi `mode`, `scale` et `bottlenecks`. Le 422 garde `scale` et `bottlenecks` à sa racine.
- `PlanMapper.toResponse` reçoit le mode.

### 422 `/problems/unbounded-plan` (D-73)

En MAXIMISE, `Unbounded` donne :

```json
{
  "type": "/problems/unbounded-plan",
  "title": "Production illimitée",
  "status": 422,
  "detail": "Rien ne limite la production de Eau : elle ne consomme aucune ressource plafonnable. Demander un débit en mode FIXED.",
  "instance": "/api/plans",
  "unboundedTargets": [{"id": "...", "name": "...", "form": "SOLID"}]
}
```

- Nouvelle `UnboundedPlanException` dans `copilot-app/planning`, traduite par `ApiExceptionHandler`, et schéma `ProblemSchemas.UnboundedProblem` avec un exemple sur `PlanController`.
- Le `detail` vient de `UnboundedExplanation` (`copilot-application`), partagé avec le MCP. Second avis Opus : il conseille le mode FIXED, pas un plafond, car seul un objectif qui ne consomme aucune source libre peut être non borné.
- En FIXED, `Unbounded` reste une anomalie : `IllegalStateException`, 500 (D-22).
- Un plan impossible à λ = 0, en MAXIMISE comme en FIXED, garde le 422 `/problems/infeasible-plan`.

### `GET /api/resources` (D-74)

```json
[{"item": {"id": "Desc_OreIron_C", "name": "Minerai de fer", "form": "SOLID"}, "mapMaximumPerMinute": 92100.0}]
```

- Les sources libres, c'est-à-dire les clés de `CatalogSource.mapMaxima()`, **dans l'ordre du catalogue**. `mapMaxima` vient d'un `Map.copyOf` et n'a donc pas d'ordre : on parcourt les items du catalogue en filtrant.
- La requête va dans `CatalogQueries` (`copilot-application`), à côté de `limitable`, pour que le MCP puisse la reprendre. Un `ResourceController` et un `ResourceDto` restent dans `copilot-app`.
- Il n'y a pas de filtre par palier : le plafond ne dépend pas de la progression.

## Tests (TDD)

`copilot-application` :
- `CatalogQueries` liste les sources libres dans l'ordre du catalogue, avec leur maximum.

`copilot-app` (MockMvc et `PlanningService`) :
- une requête sans `mode` ni `resourceLimits` répond comme avant, avec `mode` = `FIXED`, `scale` = 1 et `bottlenecks` = `[]` ;
- en MAXIMISE avec un plafond, le 200 porte `scale` > 0, le goulot `CAP` sur l'item plafonné, et des cibles égales à λ × proportions ;
- en FIXED, un plafond trop bas donne le 422 `infeasible-plan` avec `partialPlan.scale` égal au `scale` du 422 ;
- en FIXED, un plafond à 0 sur la seule source donne le 422 à λ = 0, avec `partialPlan` nul ;
- MAXIMISE sans ressource plafonnée (fixture à l'eau) donne le 422 `unbounded-plan`, avec `unboundedTargets` et `detail` en français ;
- `mode` inconnu, plafond en double ou négatif : 400 `invalid-request` avec le chemin du champ ;
- plafond sur un item qui n'est pas une source libre : 400 `unknown-reference` ;
- propriété inconnue dans un plafond : 400, comme pour une cible ;
- `GET /api/resources` répond la liste dans l'ordre attendu, avec les noms dans la langue configurée ;
- OpenAPI (`OpenApiContractTest`) : `mode`, `scale` et `bottlenecks` sont obligatoires dans `PlanResponse` ; `resourceLimits` et `mode` sont facultatifs dans `PlanRequestDto`, `ResourceLimitDto` a ses deux champs obligatoires comme `TargetDto` et son débit borné à [0, 1e6] ; chaque branche du `oneOf` du 422 a un `type` littéral ; le schéma `UnboundedProblem` est présent.

Front : `copilot-web` compile toujours. Son client généré reçoit les nouveaux champs, que le front n'utilise pas encore (PR 2).

## Hors périmètre

- Le front (PR 2), avec un court roundtable d'UX au début : sélecteur de mode, panneau des plafonds, affichage de λ et des goulots, variante `unbounded-plan` de `plan-problem`.
- Le point ouvert de D-60 dans CONTEXT.md : il sera retiré à la fin de la PR 2.
- Les limites connues de MAXIMISE aux extrêmes (CONTEXT.md, serveur MCP) : elles valent aussi pour le REST et sont notées comme telles.

## Livraison

Commits sur `feat/rest-maximise`, `./mvnw -q verify` vert, un seul passage de Dylan Dog à la fin, puis une PR dont la description résume cette spec, les choix faits et le résultat de la revue. Je ne la merge pas.
