# Spec — Balayage de la marge de D-75 à 1e6 (feat/maximise-sweep-1e6)

- Statut : **validée le 2026-11-29** (lot F de `.sixth-sense/specs/conclude-open-points.md`)
- Depuis `feat/lambda-scale-message` @ `123d80f` (pas encore sur `master`).
- **Petite tâche** : `RealGameLimitsTest` et les docs. Pas de revue.

## Objectif

Vérifier sur les vraies données (palier 9, toutes les alternatives) que des plafonds à 1e6 sur toutes les sources libres donnent, pour chaque item produit par une recette, un plan ou un résultat métier (`Infeasible`, `Unbounded`), jamais une exception, en MAXIMISE (cible 1) et en FIXED (cible 1). Et qu'aucun `Unbounded` n'apparaît là où chaque ressource utilisée est plafonnée (le cas « conseil d'ajouter un plafond qui existe déjà »).

## Issue

- Tout passe : le balayage devient un test `RealGame…` s'il tourne en moins d'une minute, sinon son résultat est noté dans D-75 ; les deux points « marge vérifiée sur 8 cas » et « UNBOUNDED près de 1e9 » sont clos.
- Un cas rompt : il devient un point ouvert précis (item, mode, exception), sans correctif dans cette branche.
