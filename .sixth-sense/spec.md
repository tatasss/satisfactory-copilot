# Spec — Recherches du MAM, PR 1 : back (D-94 à D-98)

- Statut : **validée le 2026-11-29** (points à confirmer : tous acceptés)
- Une PR : `feat/mam-research`, depuis `master` @ merge de la PR #31. La PR 2 (front, D-99) suivra sur le contrat figé.
- Spec précédente : `.sixth-sense/specs/gitignore-claude-local.md`
- Roundtable du 2026-11-29 : décisions D-94 à D-99 dans `docs/decisions.md`.

## Objectif

Le joueur dit au planificateur quelles recherches du MAM il a faites, une à une, par le REST et par le MCP. Les recettes de production qu'elles débloquent, alternatives comprises, deviennent utilisables. Aujourd'hui `Progression.upToTier` exclut le MAM : 20 items listés par `GET /api/items` (carburant ionisé, tissu, éclats de puissance, munitions, filtres…) répondent toujours 422 `UNREACHABLE`.

## Hors périmètre

- Le front (PR 2, D-99) : `copilot-web` ne change pas, sauf le client généré depuis le contrat, qui n'est pas commité.
- Les prérequis entre recherches (D-94) : une recherche cochée ne débloque pas les autres.
- Les machines ne sont pas liées au palier dans le modèle : une recherche peut débloquer une recette dont la machine vient d'un palier plus haut (le carburant de fusée et le mélangeur). C'est déjà le cas des alternatives ; ce n'est pas traité ici.

## Règles

1. **Recherches proposées (D-95)** : les schematics de type `MAM`, hors événement, dont `unlockedRecipes` n'est pas vide. Le catalogue ne garde que les recettes faites dans une machine de production, donc une recherche qui ne débloque que des bâtiments ou de l'équipement a un `unlockedRecipes` vide et n'est pas proposée. Sur les vraies données : 45 recherches, dont les quatre « Discontinued - … ».
2. **Arbre (D-96)** : préfixe du nom de classe, `Research_<Préfixe>_…`. Table écrite à la main, ordre d'affichage compris :

   | Préfixe | Arbre |
   |---------|-------|
   | `Sulfur` | Soufre |
   | `Caterium` | Catérium |
   | `Quartz` | Quartz |
   | `Mycelia` | Mycélium |
   | `PowerSlugs` | Limaces de puissance |
   | `Nutrients` | Nutriments |
   | `Alien` | Technologie alien |
   | `ACarapace`, `AO`, `AOrgans`, `AOrganisms` | Organismes aliens |

   Un préfixe absent de la table, ou un nom qui ne suit pas la forme, range la recherche dans « Autres », en dernier, sans échec. Les recherches d'un arbre sont triées par nom localisé (`NameOrder`), puis par id.
3. **Progression d'une demande (D-94, D-97)** : les schematics de `mamResearchIds` s'ajoutent à ceux du palier. Toutes les recettes qu'ils débloquent sont autorisées : elles ne sont pas retirées par l'exclusion de D-17, qui ne vise que les recettes des schematics des alternatives cochées une à une. Une recette du seul MAM nommée « Alternate: … » (tissu polyester) n'est pas alternative dans le modèle (seul `EST_Alternate` le décide) : elle est une recette standard de sa recherche. Les schematics accordés par une recherche suivent la fermeture du catalogue, comme aujourd'hui ; la liste des recettes d'une recherche (et la règle 1) les compte aussi, pour que la liste montre ce que le plan utilise (revue Dylan Dog : « Turbocarburant » accorde le schematic d'une alternative).

## Modules

### `copilot-domain`

Aucun changement. `SchematicType.MAM`, `Schematic.event` et `unlockedRecipes` suffisent.

### `copilot-application`

- `PlanQuery` reçoit `List<String> mamResearchIds`, facultatif (null = aucune). Les constructeurs courts restent.
- `PlanQueryValidator`, sur le modèle de `alternateRecipeIds` :
  - élément nul → `INVALID_REQUEST`, « ne doit pas être nul » ; doublon → `INVALID_REQUEST`, « recherche en double » ;
  - id absent du catalogue → `UNKNOWN_REFERENCE`, « recherche inconnue : X » ;
  - id d'un schematic qui n'est pas une recherche proposée (milestone, recherche d'équipement, FICSMAS) → `UNKNOWN_REFERENCE`, « X n'est pas une recherche du MAM proposée ».
- `PlanningUseCase.toPlanRequest` applique la règle 3.
- `CatalogQueries.mamResearch()` : les arbres dans l'ordre de la table, chacun avec ses recherches proposées. Types `CatalogQueries.MamTreeResearch(tree, researches)` et `CatalogQueries.MamResearch(schematic, recipes)`, où `recipes` est la liste des recettes rendues utilisables, triées par nom.
- La table des arbres est l'énumération `MamTree` de `copilot-application` (`id()`, `label()`, `of(id)`, `offered(catalog, schematic)`, `recipes(catalog, schematic)`), sans fichier de données.

### `copilot-app` (REST)

- `PlanRequestDto.mamResearchIds` (`List<String>`, facultatif), décrit dans le schéma OpenAPI. Les erreurs gardent les chemins `mamResearchIds[i]`.
- `GET /api/mam-research` → `[{id, name, researches: [{id, name, recipes: [{id, name, alternate}]}]}]`, dans l'ordre de `CatalogQueries.mamResearch()`. `id` de l'arbre = le préfixe principal, en minuscules (`sulfur`…, `other` pour « Autres »).
- `OpenApiConfig.REQUEST_SCHEMAS` ne change pas : `mamResearchIds` est une liste de chaînes de `PlanRequestDto`, déjà déclaré comme corps de requête. `openapi.json` est réécrit par son test.

### `copilot-mcp`

- `plan_production` accepte `mamResearchIds` (liste de chaînes), décrit dans son `inputSchema` ; la description de l'outil ne dit plus « MAM research is never unlocked ».
- Nouvel outil `list_mam_research()`, sans argument, qui rend le même contenu que l'endpoint. Description en anglais, résultat JSON dans `structuredContent` avec un `outputSchema`, comme les trois autres outils (D-63).

## Tests (TDD)

- Fixture `docs-sample.*.json` : ajout de trois schematics `EST_MAM` :
  - une recherche qui débloque une recette standard absente des milestones ;
  - une qui débloque une recette nommée « Alternate: … » sans disque dur (comme le tissu polyester) ;
  - une qui ne débloque qu'un bâtiment (non proposée).
  
  Les comptes des tests existants sont ajustés si la fixture les change.
- `copilot-application` :
  - liste proposée (types, événement, vide, ordre des arbres et des recherches, « Autres ») ;
  - validation (inconnue, non proposée, nulle, en double) ;
  - progression (recette utilisable avec la recherche, `UNREACHABLE` sans elle, recettes de la recherche gardées quand une alternative est cochée, alternatives cochées une à une toujours exclues hors de leur recette).
- `copilot-app` : `GET /api/mam-research` (forme et ordre) ; `POST /api/plans` avec `mamResearchIds` (200, 400 `unknown-reference` sur un chemin `mamResearchIds[0]`) ; contrat OpenAPI.
- `copilot-mcp` : `list_mam_research`, `plan_production` avec `mamResearchIds`, erreurs `isError` ; test stdio de bout en bout mis à jour (quatre outils).
- `RealGameMamResearchTest` (vraies données, `copilot-application`) : la poudre noire et le carburant de fusée deviennent planifiables avec leurs recherches, le second seulement avec « Turbocarburant » et « Charbon compacté » cochées aussi (D-94) ; 45 recherches proposées. Le tissu et le carburant ionisé ne s'y prêtent pas : ils demandent du mycélium et des limaces de puissance, ramassés sur la carte, qu'aucune recette ne produit.

## Documentation

- `copilot-application/CLAUDE.md`, `copilot-app/CLAUDE.md`, `copilot-mcp/CLAUDE.md` : nouveaux champs, endpoint et outil.
- README : outils MCP et endpoints.
- `docs/points-ouverts.md` : « Recherches du MAM inaccessibles » passe dans `docs/historique.md` à la PR 2 (le front n'y a pas encore accès) ; on y ajoute les limites relevées en revue, dont la règle de la table des arbres écrite à la main.

## Vérification et revues

- `./mvnw -q verify`, avec `SATISFACTORY_DOCS_DIR` exporté pour les tests sur les vraies données.
- `web.yml` : régénération du client depuis le nouveau contrat ; `npm run build` doit passer sans changement du front.
- Revue Dylan Dog puis revue Opus, une fois chacune, à la fin.

## Points à confirmer

1. Le nom du champ `mamResearchIds` et de l'endpoint `GET /api/mam-research`.
2. Les noms français des arbres de la table, en particulier « Organismes aliens » pour les quatre préfixes `A…`, et « Technologie alien » pour `Alien`.
3. Une recherche non proposée (milestone, équipement, FICSMAS) refusée en 400 plutôt qu'ignorée.
