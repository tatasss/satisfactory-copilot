# Spec — Test de fumée Docker : ressources, recherches du MAM et MAXIMISE (feat/docker-smoke-api)

- Statut : **validée le 2026-11-29**
- Une PR : `feat/docker-smoke-api`, depuis `master` @ `81e8289` (merge de la PR #41).
- Spec précédente : `.sixth-sense/specs/mcp-small-points.md`
- **Petite tâche** : `.github/workflows/docker.yml` et la documentation, sans code applicatif ni logique métier. Pas de revue (Démarche, étape 7).

## Objectif

Fermer le point « Test de fumée Docker » de `docs/points-ouverts/rest-mcp.md` : `docker.yml` n'appelle ni `GET /api/resources` ni une requête MAXIMISE, alors qu'ils passent par le relais nginx du front comme le reste de `/api/`.

## Comportement

Dans l'étape « Smoke test » de `docker.yml`, à travers le front (`$front/api/…`), sur la fixture :

1. `GET /api/resources` répond 200, et le corps contient `"mapMaximumPerMinute"` et `Desc_LiquidOil_C`.
2. `GET /api/mam-research` répond 200 et le corps contient `Research_Sulfur_LiquidFuel_C` (recherches du MAM, D-95, jamais relayées jusqu'ici non plus).
3. `POST /api/plans` en MAXIMISE avec un plafond (`Desc_HeavyOilResidue_C` en proportion 1, `Desc_LiquidOil_C` plafonné à 60) répond 200 avec `"mode":"MAXIMISE"` et un goulot `"kind":"CAP"`.
4. `POST /api/plans` en MAXIMISE sur l'eau (`Desc_Water_C`) répond 422 avec `"type":"/problems/unbounded-plan"` : le relais rend le 422 tel quel (D-73).

Les POST portent l'en-tête `Origin` du front, comme le POST existant (contrôle de même origine, D-54).

## Fichiers

- `.github/workflows/docker.yml`.
- Docs : point déplacé de `docs/points-ouverts/rest-mcp.md` vers `docs/historique.md` ; `docs/web/docker.md` si le test de fumée y est décrit.

## Vérification

- Le script du test de fumée est lancé en local contre le compose sur la fixture (même dossier et ports que la CI) avant la PR, si Docker Desktop tourne ; sinon, la CI de la PR (`docker.yml`) fait foi.
- Aucune nouvelle décision : c'est une couverture de test.
