# Spec — Échelle de λ : le message nomme le palier rompu (feat/lambda-scale-message)

- Statut : **validée le 2026-11-29** (lot E de `.sixth-sense/specs/conclude-open-points.md`)
- Depuis `feat/container-jvm-health` @ `d73ddbb` (pas encore sur `master`).
- **Petite tâche** : `ProductionPlanner.descend` et `ScaleLadderTest`, plus les docs. Pas de revue.

## Comportement

Quand aucun palier n'aboutit et qu'une rupture a eu lieu (E-03), `descend` lève une nouvelle `LevelBreakdown` dont le message reprend celui de la dernière rupture (état et niveau) et ajoute le palier : « … (scale ladder exhausted, last breakdown at step 0.99 × λ*, λ = …) », avec la rupture d'origine pour cause. En anglais, comme les autres messages internes du solveur (seulement journalisés, jamais montrés : le 500 n'a pas de détail).

## Tests

`ScaleLadderTest.a_breakdown_is_raised_when_no_step_succeeds` : l'exception levée est une `LevelBreakdown` dont le message contient « at level MACHINES » et « step 0.99 », et dont la cause est la dernière rupture.
