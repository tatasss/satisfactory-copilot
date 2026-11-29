# Spec — Recherches du MAM : arbres repliables (D-102)

- Statut : **validée le 2026-11-29** (choix A à D acceptés)
- Une PR : `feat/web-mam-tree-collapse`, depuis `master` @ merge de la PR #33.
- Spec précédente : `.sixth-sense/specs/web-mam-research.md`
- Petite fonctionnalité, front seul, sans roundtable : les choix sont listés plus bas pour validation.

## Objectif

Dans la section « Recherches du MAM », chaque arbre (Caterium, Quartz, Soufre…) se replie et se déplie, pour que la liste reste courte et qu'on aille droit à l'arbre voulu.

## Hors périmètre

- Aucun changement du back, du contrat ni du panneau Objectif.
- Pas de bouton « Tout déplier / Tout replier ».

## Comportement

1. Le nom de l'arbre devient un bouton de dépliage : `<button>` natif avec une icône chevron (`chevron_right` replié, `expand_more` déplié), `aria-expanded` et `aria-controls` vers la liste de ses recherches. Le groupe (`role="group"`) reste nommé par ce nom.
2. **Tous les arbres sont repliés au départ.** Un clic (ou Entrée / Espace) sur le nom bascule l'arbre ; les autres ne bougent pas.
3. Le bouton d'un arbre affiche le compte de ses cases cochées, comme l'en-tête de la section : « Caterium · 2 cochées » (« 1 cochée »). Un arbre replié montre donc qu'il contient des recherches cochées.
4. L'état replié de chaque arbre est local à `MamResearch` (un `signal` des ids dépliés) : il n'appartient pas au formulaire et n'est pas remis à zéro par « Réinitialiser » (qui replie déjà toute la section).
5. Style : bouton sans fond, police `title-small` actuelle, pleine largeur, jetons `--mat-sys-*` seulement, focus visible.

## Choix à confirmer

- A. Bouton natif plutôt qu'un `mat-expansion-panel` imbriqué (plus léger dans un panneau déjà repliable, pas de double élévation).
- B. Arbres repliés par défaut.
- C. Compte des cochées sur chaque arbre.
- D. État local, non remis à zéro par « Réinitialiser ».

## Fichiers

- `copilot-web/src/app/planner/objective/mam-research/mam-research.{ts,html,scss,spec.ts}`
- `docs/decisions.md` (D-102), index de `CONTEXT.md`, section « Recherches du MAM » de `copilot-web/CLAUDE.md`.

## Tests (`mam-research.spec.ts`)

- les arbres sont repliés au départ : leurs cases ne sont pas affichées, le bouton a `aria-expanded="false"` ;
- un clic sur le nom d'un arbre déplie ses recherches et seulement les siennes, un second clic le replie ;
- le bouton d'un arbre compte ses cases cochées (« · 1 cochée », « · 2 cochées »), rien quand aucune ;
- une case cochée reste cochée après repli et dépliage de son arbre ;
- `aria-controls` du bouton désigne la liste de l'arbre ;
- les tests existants dépliant d'abord l'arbre concerné.

Vérification : `npm run lint`, `npm test`, `npm run build` dans `copilot-web/`. Pas de revue (petite tâche).
