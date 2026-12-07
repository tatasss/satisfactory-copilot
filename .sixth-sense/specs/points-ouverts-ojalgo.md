# Spec — Correctifs à prévoir après l'issue #58 d'ojAlgo (docs/points-ouverts-ojalgo)

- Statut : **validée le 2026-12-06**
- Depuis `master` @ `0ba64b8`. Petite tâche de documentation, sans logique métier : pas de roundtable ni de revue.

## Objectif

Garder une trace de ce que le mainteneur d'ojAlgo a établi dans l'issue #58 et des correctifs à faire à la prochaine mise à jour d'ojAlgo, pour ne pas les perdre d'ici là.

## Fichiers

- `docs/points-ouverts/solveur.md` :
  - nouveau point **Faux UNBOUNDED d'ojAlgo 58 (T8, U-01)** : corrigé dans ojAlgo (commit `3413173`, prochaine version). Cause établie par le mainteneur : les cycles de recettes à effet net nul (emballer puis déballer, alternatives qui se compensent) sont des directions non bornées à coût réduit nul ; les coûts réduits mis à jour par incréments avaient dérivé à −3,3 × 10⁻⁷, et le cycle passait pour améliorant. La borne λ ≤ 1 n'était pas la cause : elle changeait seulement le point de départ. La cause « rapport des cibles » notée par T8 dans l'historique est donc infirmée. À faire à la mise à jour : la sentinelle de `RealGameSolverTest` (`a_fixed_scale_lp_wrongly_unbounded_is_solved_again_without_the_unit_bound`) échouera ; la retirer, et garder la reprise (conseil du mainteneur).
  - nouveau point **Petits modèles en tableau dense** : ojAlgo résout les petits modèles avec un tableau dense, où le même défaut reste possible, rarement. `model.options.sparse = Boolean.TRUE` force le simplexe révisé creux ; à évaluer sur toute la suite avec la mise à jour, puisque ça change la résolution de tous les modèles.
  - point existant **Reprise sans presolve (T6)** : ajouter que le modèle du niveau MACHINES de {QuartzCrystal 10⁻³} (INFEASIBLE avec presolve, OPTIMAL sans) a été transmis au mainteneur dans l'issue #58, réponse en attente.
- `.sixth-sense/specs/readme-vitrine.md` : la spec précédente, archivée.

## Tests

Aucun : documentation seule. `./mvnw -q verify` n'est pas concerné.
