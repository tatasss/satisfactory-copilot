# ADR 0001 — Solveur par programmation linéaire, résultat en graphe de flux (D-01)

- Statut : Acceptée
- Date : 2026-11-21

## Contexte

`copilot-solver` doit calculer une chaîne de production pour un objectif donné à partir du `GameCatalog`,
en tenant compte de trois choses :

- les sous-produits ;
- les recettes alternatives, autorisées ou non ;
- les ressources brutes, qui sont limitées.

Une expansion récursive en arbre (une recette par item) ne tient pas ces exigences :

- un sous-produit ne peut pas réduire un besoin calculé dans une autre branche ;
- les cycles (Recycled Plastic ↔ Recycled Rubber, eau) bouclent à l'infini ;
- un plafond de ressource ne peut pas faire basculer le choix vers une recette alternative.

## Décision

- Le calcul se fait par **programmation linéaire** :
  - une variable par recette autorisée : le nombre de machines, fractionnaire et ≥ 0 ;
  - une contrainte de bilan par item : production − consommation ≥ demande ;
  - une contrainte par ressource brute : extraction ≤ plafond.
- Dès la première version, la solution est livrée sous forme de **graphe de flux** : recettes et ressources en nœuds, débits d'items en arcs.

## Conséquences

- Il faut choisir une **fonction objectif**. C'est une décision à part entière (voir D-02).
- Le graphe de flux peut contenir des cycles. Toute présentation en arbre devra les traiter.
- Le module solveur a le droit d'avoir des dépendances (bibliothèque LP). Le domaine reste pur.
