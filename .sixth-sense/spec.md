# Spec — Faux INFEASIBLE du presolve corrigé dans ojAlgo (docs/ojalgo-presolve-corrige)

- Statut : **validée le 2026-12-07** (demande directe de l'utilisateur : « met à jour »)
- Depuis `master` @ `f19eaed`. Petite tâche de documentation, sans logique métier : pas de roundtable ni de revue.

## Objectif

Le mainteneur d'ojAlgo a corrigé le faux INFEASIBLE du presolve (T6, issue #58). Le point ouvert disait « réponse en attente » : y noter le correctif, sa cause et ce qu'il change à la mise à jour, et fixer dans le module la règle qui évite le seul piège annoncé (le nouvel état `DISTINCT`).

## Fichiers

- `docs/points-ouverts/solveur.md`, point **Reprise sans presolve (T6)** : corrigé dans ojAlgo (commit `234bca9`), prochaine version. Cause : intervalle de la recette de 2,9 × 10⁻¹⁰, sous la part absolue (5 × 10⁻⁹) de la tolérance, donc fixé au milieu, alors que le figement de WEIGHTED_RESOURCES, pas encore appliqué, le limitait un peu plus. À la mise à jour : le minimum de MACHINES sort à 5 × 10⁻⁷ relatif de l'optimum exact (sous le figement de 10⁻⁶), et l'état peut être `DISTINCT` au lieu d'`OPTIMAL`.
- `copilot-solver/CLAUDE.md` : règle « un état de solveur se teste par `isOptimal()`, jamais par `== OPTIMAL` (ojAlgo rend aussi `DISTINCT`) ». Le code la respecte déjà.
- `.sixth-sense/specs/points-ouverts-ojalgo.md` : la spec précédente, archivée.

## Tests

Aucun : documentation seule.
