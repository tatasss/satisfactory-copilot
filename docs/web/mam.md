# copilot-web — Recherches du MAM (D-99 à D-101)

Règles de `copilot-web` propres à cette fonctionnalité, à lire avant d'y toucher. Les règles du module sont dans [copilot-web/CLAUDE.md](../../copilot-web/CLAUDE.md).

- `CatalogState.mamResearch` lit `GET /api/mam-research` au démarrage ; il compte dans `catalogLoading`, `catalogFailed` et `retryCatalog`.
- `mamResearchIds` est un champ du modèle du panneau Objectif ; `MamResearch` (`planner/objective/mam-research/`) l'affiche : un groupe par arbre (`role="group"`), une `mat-checkbox` par recherche, décrite par les recettes qu'elle débloque (`aria-describedby`), en-tête « Recherches du MAM · N cochée(s) ». L'état replié appartient au panneau ; « Réinitialiser » vide et replie. `mamResearchIds` ne part que s'il n'est pas vide.
- Arbres repliables (D-102) : le nom d'un arbre est un `<button>` (`.mam-tree-toggle`, `aria-expanded`, `aria-controls`) suivi du compte de ses cases cochées. Tous repliés au départ ; les ids dépliés sont un `signal` local de `MamResearch`, hors formulaire, que « Réinitialiser » ne touche pas. Les cases d'un arbre replié ne sont pas rendues (`@if`) : un test qui coche une case déplie d'abord son arbre.
- Alternatives accordées (D-100) : le panneau calcule `grantedAlternates`, les `RecipeRefDto` `alternate` des recherches cochées, une fois chacune, et le passe à `AlternateRecipes`. Le groupe s'affiche donc même si `GET /api/alternate-recipes` manque.
  - Une alternative accordée sort de la chip-listbox et du champ d'ajout pour un `mat-chip-set` à part (`.granted-chips`, chips `highlighted` sans action ni case : `disabled` les grisait au point d'effacer le surlignage). Le groupe est un conteneur `role="group"` nommé par la légende « Acquises par une recherche du MAM cochée », car le chip-set a le rôle presentation.
  - Exception : une alternative cochée à la main reste cochée dans la liste tant que le switch est actif. Hors de la liste, la chip-listbox la retirerait de la sélection au prochain clic. Switch coupé, la liste est inactive et ne touche pas à la sélection, et la chip passe dans le groupe.
  - Décocher une alternative accordée l'envoie dans le groupe. Sa chip disparaît avec le focus, et `keepFocus` le rend à la liste, ou au champ d'ajout.
  - Une alternative accordée ne part jamais dans `alternateRecipeIds` du seul fait d'être accordée.
