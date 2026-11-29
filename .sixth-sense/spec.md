# Spec — Formulaire du client : trois points ouverts (feat/web-form-open-points)

- Statut : **validée le 2026-11-29** (choix A à D acceptés)
- Une PR : `feat/web-form-open-points`, depuis `master` @ `e681f74` (merge de la PR #36).
- Spec précédente : `.sixth-sense/specs/split-docs.md`
- Module : `copilot-web` seulement. Fonctionnalité (logique de formulaire sur plusieurs fichiers) : revues Dylan Dog puis Opus à la fin.

## Objectif

Fermer trois limites notées dans `docs/points-ouverts/web.md` (« Vue Graphe, suite », revues de D-103 et D-106) :

1. **Mode choisi pendant le chargement du catalogue écrasé** (D-103) : la bascule Débit fixe / Maximiser avant le premier calcul ne rend pas le formulaire `dirty` ; la restauration de « Réessayer » remet alors le mode sauvegardé et recalcule, contre le choix de l'utilisateur.
2. **Erreur du serveur effacée sans envoi** (D-106) : `submitForm()` lève les erreurs de champ du serveur avant de savoir si la requête partira ; si une autre erreur, côté client, bloque l'envoi, l'erreur du serveur disparaît jusqu'au prochain envoi.
3. **Instantané refusé en silence** (D-103) : une sauvegarde illisible (le plus souvent un client périmé après un déploiement, cas même où « Réessayer » sert) est effacée et le formulaire reste vide, sans message.

## Comportement

### 1. Changer de mode compte comme une saisie

1. `ObjectivePanel.changeMode()` note que l'utilisateur a choisi un mode (booléen privé `modeChosen`). `restore()` ne restaure rien si le formulaire est `dirty` **ou** si un mode a été choisi : la saisie de l'utilisateur l'emporte, comme pour les champs (D-103).
2. Réinitialiser remet `modeChosen` à faux, comme il remet le formulaire à l'état neuf.

### 2. L'erreur du serveur reste tant que rien n'est envoyé

1. `submitForm()` lève toujours les erreurs du serveur avant de valider (sinon la même valeur ne pourrait pas être renvoyée, D-106), puis appelle `submit()` : si le formulaire reste invalide sans elles, `onInvalid` les remet (`PlannerState.restoreFieldErrors()`, qui revient à « aucune levée ») et déplie « Mes ressources » si un plafond est en erreur.
2. Résultat : une soumission bloquée montre à la fois l'erreur du client et l'erreur du serveur ; une soumission qui part les lève comme aujourd'hui. Vaut pour Calculer, la bascule de mode, « Passer en débit fixe » et la restauration.

### 3. Un instantané illisible est signalé

1. `takePendingPlan()` distingue « rien à reprendre » (pas de clé, stockage inaccessible ou clé impossible à effacer : silencieux, comme aujourd'hui, pour ne pas répéter le message à chaque démarrage) et « instantané illisible » (JSON invalide, mode inconnu) : il renvoie alors `'invalid'`.
2. `restore()` renvoie `'restored'`, `'kept'` (saisie de l'utilisateur, point 1 : silencieux) ou `'invalid'` (forme refusée par `readObjective`).
3. Sur `'invalid'`, la page affiche un bandeau d'avertissement (`ProblemBanner`, `tone="warning"`, `role="alert"`) en tête des résultats : « Ton formulaire n'a pas pu être repris après le rechargement : saisis-le à nouveau. » Il disparaît au prochain calcul ou à Réinitialiser (signal `PlannerState.restoreFailed`, remis à faux par `calculate()` et `reset()`).
4. L'état vide (« Choisis un item… ») reste affiché sous le bandeau.

## Fichiers

- `planner/objective/objective-panel/objective-panel.ts` (+ `.spec.ts`) : `modeChosen`, `restore()` à trois issues, remise des erreurs du serveur.
- `planner/planner-state.ts` : `restoreFieldErrors()`, `restoreFailed` (testés par le panneau et la page).
- `planner/planner-page/pending-plan.ts` : `'invalid'` (testé par la page, comme jusqu'ici).
- `planner/planner-page/planner-page.ts`, `.html` (+ `.spec.ts`) : bandeau.
- Docs : `docs/decisions/D-108.md` (+ ligne d'index de `CONTEXT.md`), points déplacés de `docs/points-ouverts/web.md` vers `docs/historique.md`, `docs/web/vue-du-plan.md` si la restauration y est décrite.

## Tests (TDD)

1. Panneau : un changement de mode avant la restauration la fait refuser (`'kept'`), le mode choisi reste et rien n'est calculé ; après Réinitialiser, la restauration repasse.
2. Panneau : une erreur du serveur sur le débit, puis une soumission avec l'item vidé : les deux erreurs s'affichent et aucune requête ne part ; corriger l'item et resoumettre la même valeur de débit envoie la requête (D-106 gardé).
3. `takePendingPlan` : JSON invalide et mode inconnu → `'invalid'` ; pas de clé, `getItem` ou `removeItem` qui lèvent → `undefined`.
4. Panneau : instantané mal formé → `'invalid'`, formulaire inchangé.
5. Page : instantané illisible → bandeau d'avertissement ; il disparaît au calcul suivant et à Réinitialiser ; instantané refusé parce que l'utilisateur a saisi → pas de bandeau.

## Choix à valider

- **A.** Point 1 : changer de mode **annule toute la restauration** (règle de `dirty`). Écarté : restaurer les champs en gardant le mode choisi (deux règles différentes pour une même « saisie de l'utilisateur »).
- **B.** Point 2 : lever puis **remettre** les erreurs du serveur si l'envoi est bloqué. Écarté : valider sans les erreurs du serveur (Signal Forms ne sépare pas les validateurs ; il faudrait un second arbre de validation).
- **C.** Point 3 : **bandeau d'avertissement visible**, jusqu'au calcul suivant ou Réinitialiser. Écartés : annonce seule dans la région `role="status"` (invisible pour un voyant) ; bandeau avec bouton Fermer (un contrôle de plus pour un cas rare).
- **D.** Point 3 : stockage inaccessible ou clé impossible à effacer restent **silencieux** (pas d'instantané lisible, ou message répété à chaque démarrage).
