# Spec — Finitions du client : trois points ouverts (feat/web-polish-open-points)

- Statut : **validée le 2026-11-29** (choix A à C acceptés)
- Une PR : `feat/web-polish-open-points`, depuis `master` @ `c51e64a` (merge de la PR #37).
- Spec précédente : `.sixth-sense/specs/web-form-open-points.md`
- Module : `copilot-web` seulement. Fonctionnalité (logique d'affichage sur plusieurs fichiers) : revues Dylan Dog puis Opus à la fin.

## Objectif

Fermer trois limites de `docs/points-ouverts/web.md` :

1. **Chip poussée hors du repli par un ajout** (D-69) : une alternative ajoutée par le champ prend sa place dans l'ordre de D-34 ; si elle tombe parmi les 6 premières, l'ancienne 6ᵉ chip non cochée passe sous le repli.
2. **« N débloquables via les disques durs » compte aussi les alternatives qu'une recherche accorde** (revue Dylan Dog de `feat/web-mam-research`).
3. **Deux options de même nom indiscernables** (D-105) : la liste des items montre le nom seul.

## Comportement

### 1. Un ajout ne cache plus aucune chip

1. La fenêtre du repli compte les 6 premières chips **proposées pour l'objectif ou le plan** (produit principal pertinent, D-34), et non plus les 6 premières de toute la liste. Les chips gardées (cochées, ou cochées depuis le dernier repli) restent visibles où qu'elles soient, comme aujourd'hui.
2. Une alternative ajoutée par le champ n'est jamais pertinente (le champ ne propose que les autres) : elle s'affiche à sa place dans l'ordre de D-34, parce qu'elle est cochée, sans entrer dans la fenêtre. Aucune chip visible ne disparaît.
3. `foldChips` reçoit le prédicat « compte dans la fenêtre » ; le compte du bouton (« Voir les N autres ») suit la même règle.

### 2. Le compte des alternatives reste tel quel (aucun code)

`Recipe.alternate` vaut vrai exactement quand un schematic `ALTERNATE` (disque dur) débloque la recette, invariant vérifié par `GameCatalog.checkProvenance()`. Les 4 alternatives qu'une recherche du MAM accorde aussi (charbon de bois, charbon de biomasse, turbocarburant conditionné et non conditionné) sont donc bien débloquables par disque dur : le libellé est juste. Le point passe dans l'historique avec cette explication.

### 3. Les items de même nom portent leur forme

1. Quand plusieurs items ont le même nom (accents et casse ignorés), chacun s'affiche avec sa forme : « Jumeau (solide) », « Jumeau (liquide) », « Jumeau (gaz) ». Les autres items gardent leur nom seul.
2. Ce libellé sert aux options, au champ une fois l'item choisi (`displayWith`), au filtre des options et à la saisie à la main : taper « jumeau (liquide) » désigne le liquide seul. Taper « Jumeau » reste ambigu (message de D-105 inchangé).
3. Le libellé est calculé une fois par catalogue (`computed`, map id → libellé), dans une fonction pure de `shared/format/` (`itemLabels(items)`).

## Fichiers

- `planner/objective/alternate-recipes/alternate-recipes.ts` (+ `.spec.ts`) : fenêtre du repli.
- `shared/format/` : `itemLabels` (+ test) ; `planner/objective/objective-panel/objective-panel.ts`, `.html` (+ `.spec.ts`) : libellés des items.
- Docs : `docs/decisions/D-109.md` (repli) et `D-110.md` (libellés), lignes d'index de `CONTEXT.md`, « Révisée par » dans D-69 et D-105, points déplacés de `docs/points-ouverts/web.md` vers `docs/historique.md`.

## Tests (TDD)

1. `foldChips` : une chip cochée hors fenêtre placée avant la 6ᵉ chip pertinente ne cache pas cette dernière.
2. `AlternateRecipes` : avec 6 chips pertinentes, ajouter par le champ une alternative classée parmi elles → les 6 restent visibles, plus l'ajoutée, et aucun bouton n'apparaît.
3. `itemLabels` : noms uniques inchangés ; deux noms égaux sans accents ni casse → suffixe de forme.
4. Panneau : les options montrent « Jumeau (solide) » et « Jumeau (liquide) » ; le choix affiche le libellé dans le champ ; taper « jumeau (liquide) » envoie l'id du liquide ; « Jumeau » reste refusé.

## Choix à valider

- **A.** Point 1 : la fenêtre ne compte que les chips pertinentes. Écartés : mettre les chips ajoutées en fin de liste (casse l'ordre de D-34) ; agrandir la fenêtre d'une chip par ajout (règle plus obscure).
- **B.** Point 2 : aucun changement, le libellé est juste. Écarté : retirer ces 4 alternatives du compte (il deviendrait faux).
- **C.** Point 3 : suffixe de forme entre parenthèses, seulement en cas de doublon, et accepté à la saisie. Écartés : suffixe toujours affiché (bruit sur 195 items sans doublon) ; montrer l'id du jeu (illisible).
