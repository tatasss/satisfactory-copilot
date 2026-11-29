# Spec — Recherches du MAM, PR 2 : front (D-99 à D-101)

- Statut : **validée le 2026-11-29** (points à confirmer : tous acceptés)
- Une PR : `feat/web-mam-research`, depuis `master` @ merge de la PR #32 (back, contrat figé).
- Spec précédente : `.sixth-sense/specs/mam-research-back.md`
- Décisions : D-94 à D-99 (roundtable du 2026-11-29), D-100 et D-101 (tranchées pour cette spec), dans `docs/decisions.md`.

## Objectif

Dans le panneau Objectif, le joueur coche les recherches du MAM qu'il a faites. Le plan les prend en compte (`mamResearchIds`), et les alternatives qu'elles accordent se voient comme utilisées. Le point ouvert « Recherches du MAM inaccessibles par l'API » est alors clos.

## Hors périmètre

- Aucun changement du back ni du contrat (`openapi.json` inchangé).
- Pas de déduction des prérequis (D-94), pas de mémoire des recherches entre deux visites (le formulaire ne persiste rien aujourd'hui).
- Le diagnostic d'un objectif inatteignable ne nomme pas la recherche manquante (point ouvert du back).

## Comportement

1. **Lecture (D-95)** : `CatalogState.mamResearch`, `mamResearchResource(() => ({}))` généré, lu une fois au démarrage comme les items, les alternatives et les ressources. Il entre dans `catalogLoading`, `catalogFailed` et `retryCatalog`. Rien ne s'affiche tant que la liste est vide (comme « Mes ressources »).
2. **Section « Recherches du MAM » (D-99, D-101)** : nouveau composant `planner/objective/mam-research/` (`MamResearch`), placé sous « Mes ressources ».
   - Un `mat-expansion-panel` replié par défaut. Son en-tête dit « Recherches du MAM », puis « Recherches du MAM · 3 cochées » (« 1 cochée ») dès qu'une case est cochée.
   - Une consigne : « Coche chaque recherche faite : une recherche ne coche pas celles qui la précèdent. »
   - Un groupe par arbre, dans l'ordre reçu, avec le nom de l'arbre en sous-titre (`role="group"`, `aria-labelledby` sur le sous-titre).
   - Une `mat-checkbox` par recherche, à son nom. En dessous, en petit et en couleur atténuée (`--mat-sys-on-surface-variant`), les noms des recettes qu'elle rend utilisables, séparés par des virgules. Ce texte est relié à la case par `aria-describedby`.
   - Le composant reçoit les arbres et le champ `FieldTree<string[]>` des recherches cochées, et l'état replié en `model()`, comme `resource-limits` (D-84).
3. **Formulaire** : le modèle du panneau reçoit `mamResearchIds: string[]` (vide au départ). « Calculer » envoie `mamResearchIds` seulement s'il n'est pas vide. « Réinitialiser » le vide et replie la section. Changer de mode recalcule avec les cases actuelles (D-81).
4. **Alternatives accordées (D-100)** : les recettes `alternate: true` des recherches cochées forment l'ensemble des alternatives accordées. `AlternateRecipes` le reçoit en entrée.
   - Leur chip est proposée même si son produit n'est pas dans l'objectif ou le dernier plan.
   - Elle reste visible au repli (D-69) : le groupe est hors de la liste repliable.
   - Elle s'affiche dans un groupe de chips à part (`mat-chip-set`), surlignée et non cliquable, que le switch soit actif ou non, sous la légende visible « Acquises par une recherche du MAM cochée », reliée par `aria-labelledby`. Écart à la première version de cette spec : une infobulle ne s'affiche pas sur une chip inactive, et une chip cochée sans être dans la valeur de la chip-listbox y entrerait au prochain clic.
   - Elle n'entre pas dans `alternateIds` : décocher la recherche la rend à son état d'avant. Si l'utilisateur l'avait cochée lui-même, elle reste cochée dans la liste tant que le switch est actif, reste dans `alternateIds` et part comme aujourd'hui ; switch coupé, elle passe dans le groupe sans quitter `alternateIds`. La décocher à la main l'envoie dans le groupe, et le focus revient à la liste (revues Dylan Dog et Opus).
   - Le champ « Ajouter une alternative » ne propose pas une alternative déjà accordée.
5. **Erreurs (D-36)** : un id refusé par le serveur répond 400 `unknown-reference` : le bandeau existant l'affiche. Une liste venue du serveur ne peut pas produire ce cas en usage normal.

## Fichiers

- `shared/catalog/catalog-state.ts` (+ spec) : `mamResearch`.
- `planner/objective/mam-research/` : `mam-research.ts`, `.html`, `.scss`, `.spec.ts`.
- `planner/objective/objective-panel/` : modèle, envoi, réinitialisation, `grantedAlternates`, template (+ spec).
- `planner/objective/alternate-recipes/` : entrée `granted` (les `RecipeRefDto` accordées), groupe « Acquises » à part, champ d'ajout (+ spec).
- `testing/samples.ts` : un échantillon de `MamTreeDto[]`.
- Doc : `copilot-web/CLAUDE.md` (section MAM), `docs/points-ouverts.md` (le point du MAM passe dans `docs/historique.md`), README si l'écran y est décrit.

## Tests (TDD, Vitest + harnesses Material)

- `CatalogState` : la liste lue, et un échec qui entre dans `catalogFailed` et `retryCatalog`.
- `MamResearch` :
  - groupes par arbre dans l'ordre reçu, nom de l'arbre, case et recettes de chaque recherche ;
  - le compte dans l'en-tête (0, 1, plusieurs) ;
  - cocher et décocher change le champ ;
  - les recettes décrivent la case (`aria-describedby`).
- `ObjectivePanel` :
  - `mamResearchIds` envoyé quand des cases sont cochées, absent sinon ;
  - « Réinitialiser » vide et replie la section ;
  - changer de mode garde les cases ;
  - la section est absente tant que la liste n'est pas chargée.
- `AlternateRecipes` :
  - une alternative accordée s'affiche dans le groupe « Acquises », surlignée, nommée par la légende, même switch coupé ;
  - elle n'entre pas dans `alternateIds` ;
  - elle revient à son état d'avant quand la recherche est décochée, y compris quand l'utilisateur l'avait cochée lui-même ;
  - elle n'est plus proposée dans le champ d'ajout.

## Vérification et revues

- `npm run lint`, `npm test -- --watch=false`, `npm run build`. Le back ne change pas : `./mvnw -q verify` n'est pas nécessaire.
- Vérification dans le navigateur, sur le back lancé avec les vraies données. Je coche « Turbocarburant », « Charbon compacté » et « Carburant de fusée », je vérifie que le carburant de fusée se planifie, et que le turbocarburant conditionné et non conditionné s'affichent dans le groupe « Acquises ». Je joins une capture.
- Revue Dylan Dog puis revue Opus, une fois chacune, à la fin.

## Points à confirmer

1. Les textes : la consigne de la section, « N cochée(s) » dans l'en-tête, et « Acquises par une recherche du MAM cochée » (au pluriel, comme la légende d'un groupe).
2. La place de la section, sous « Mes ressources » et au-dessus des alternatives.
