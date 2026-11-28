# Spec : MAXIMISE et plafonds saisis dans le front (PR 2 de D-70)

Branche : `feat/web-maximise`, depuis `master` (avec la PR #19). Décisions : D-76 à D-79 (CONTEXT.md). Le contrat REST est celui de D-71 à D-75 : rien ne change côté Java.

## But

Le client Angular envoie `mode` et `resourceLimits` à `POST /api/plans`, affiche λ et les goulots d'un plan maximisé et traite le 422 `/problems/unbounded-plan`. Une fois livré, le point ouvert de D-60 est retiré de CONTEXT.md.

## Comportement

### Mode (D-76)

- Un `mat-button-toggle-group` en tête du panneau Objectif (`objective-panel`), avec « Débit fixe » (`FIXED`, par défaut) et « Maximiser » (`MAXIMISE`).
- En Maximiser, le libellé des champs des objectifs devient « Proportion » et l'unité « /min » disparaît. Les bornes de saisie ne changent pas ([1e-6, 1e9]).
- Changer de mode garde les nombres saisis et relance le calcul comme toute modification du formulaire.
- Le mode vit dans `PlannerState`, à côté des objectifs, du palier et des alternatives, et il part dans la requête.

### Plafonds (D-77)

- Une section repliable « Mes ressources » (`mat-expansion-panel`) sous les objectifs, repliée par défaut, dans les deux modes.
- Les ressources viennent de `GET /api/resources`, chargé une fois avec le catalogue. Il y a une ligne par source, dans l'ordre reçu : le nom de la ressource, puis un champ numérique dont l'unité suit sa forme (pièces/min ou m³/min).
- Un champ vide vaut le maximum de la carte, affiché en grisé dans le champ (`placeholder`, formaté en français). 0 veut dire « je n'ai pas cette ressource ».
- La saisie est bornée à [0, 1e6] (D-75), avec les mêmes règles d'erreur de champ que les objectifs. Une erreur de champ renvoyée par le serveur (`resourceLimits[i].ratePerMinute`) s'affiche sous la bonne ligne (`field-paths.ts`).
- Seuls les champs remplis et valides partent dans `resourceLimits`. Quand aucun ne l'est, le champ est absent de la requête.
- L'en-tête de la section compte les plafonds saisis : « Mes ressources · 2 plafonds ».

### Résultat maximisé (D-78)

- En Maximiser, une carte en tête de `summary-cards` affiche « × 2,62 », λ arrondi à deux décimales, puis les goulots : « limité par » suivi des noms, avec « plafond atteint » pour un `CAP` et « surplus interdit » pour un `FORBIDDEN_SURPLUS`.
- En Débit fixe, rien ne change : pas de carte, et le plan partiel garde `plan-problem`.

### Production illimitée (D-79)

- `problem.ts` reçoit une variante `unbounded` (`/problems/unbounded-plan`), distinguée par le `type` littéral du client généré : `detail` et `unboundedTargets`.
- `plan-problem` l'affiche avec le titre « Production illimitée », le `detail` du serveur et les noms des objectifs concernés.
- Un bouton « Passer en débit fixe » met le mode à `FIXED` et relance le calcul avec les mêmes nombres.

## Tests (Vitest, TDD)

- `PlannerState` :
  - la requête porte `mode` et seulement les plafonds remplis ;
  - sans plafond saisi, `resourceLimits` est absent ;
  - changer de mode garde les objectifs et relance le calcul.
- `objective-panel` :
  - la bascule change le libellé en « Proportion » ;
  - la section « Mes ressources » est repliée par défaut, affiche le maximum en grisé et compte les plafonds saisis ;
  - un plafond négatif ou au-delà de 1e6 est refusé ;
  - une erreur de champ du serveur s'affiche sous la bonne ligne.
- `summary-cards` : la carte λ et ses goulots apparaissent en Maximiser et sont absents en Débit fixe.
- `problem.ts` / `plan-problem` : un 422 `unbounded-plan` donne la variante `unbounded`, et le bouton bascule en débit fixe et relance le calcul.
- `npm run lint`, `npm test -- --watch=false` et `npm run build` passent. Le client est régénéré par `gen:api`.

## Hors périmètre

- Les points ouverts du REST MAXIMISE (le balayage à 1e6, le test de fumée Docker).
- La persistance du mode et des plafonds entre deux visites : ils suivent la règle actuelle du formulaire.

## Livraison

Les commits vont sur `feat/web-maximise`. Je fais un seul passage de Dylan Dog à la fin, puis le second avis Opus. Tu pousses, puis j'ouvre la PR, avec une description qui résume la spec, les choix faits et la revue. Je ne la merge pas.
