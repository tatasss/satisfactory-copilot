# Spec — Recherche : NFKD au lieu de NFD (feat/search-nfkd)

- Statut : **validée le 2026-11-29**
- Une PR : `feat/search-nfkd`, depuis `master` @ `bb90065`. Spec précédente : `.sixth-sense/specs/docker-smoke-api.md`.
- **Petite tâche** : `CatalogQueries.normalize` (une ligne) et son test, plus les docs. Pas de revue.

## Objectif

Fermer le point « Repli de la recherche » de `docs/points-ouverts/rest-mcp.md` (D-111, revue Opus) : NFD ne replie ni les ligatures (« ﬁ »), ni la pleine chasse (« ｐｅｔｒｏｌｅ »), ni les exposants (« ² »).

## Comportement

`normalize` décompose en NFKD au lieu de NFD ; la table de D-111 (ß, œ, ø…) reste, ces lettres n'ayant pas de décomposition même en NFKD. « ｐｅｔｒｏｌｅ » trouve « Pétrole brut », « ﬁ » devient « fi », « ²² » devient « 22 ».

## Tests

`CatalogQueriesTest` : `normalize("ｐｅｔｒｏｌｅ ﬁ ²")` = « petrole fi 2 » ; la recherche « ｐｅｔｒｏｌｅ » trouve « Pétrole brut ». Les tests existants restent verts.
