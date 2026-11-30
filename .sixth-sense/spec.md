# Spec — « Mon usine » : une section par écran, recherche et pagination du bilan (feat/factory-sections)

- Statut : **validée le 2026-11-30**
- Depuis `master` @ `27fd456` (PR #47 et #48 mergées).
- **Fonctionnalité** (plus de 3 fichiers, aucune logique métier) : `copilot-web/src/app/factory/` seulement, plus la doc. Revues Dylan Dog puis Opus à la fin.

## Objectif

Sur « Mon usine », chaque bloc (bilan par item, machines arrêtées ou sous-utilisées, électricité) occupe tout l'écran, et la molette fait passer d'un bloc à l'autre. Le bilan se lit sans barre de défilement : une recherche par item et une pagination dont le nombre de lignes suit la hauteur de l'écran.

## 1. Sections plein écran (`factory-page`)

- **Barre de dépôt fixe** : la zone de dépôt (`save-drop`), compactée sur une ligne une fois la sauvegarde lue (nom du fichier, état, « Changer de sauvegarde », « Retirer »), reste en haut, hors du défilement : on peut toujours changer de fichier.
- **Zone de défilement** sous la barre : hauteur = écran moins barre du haut et barre de dépôt (`100dvh` moins leurs hauteurs, en flex), `overflow-y: auto`, `scroll-snap-type: y proximity`. Chaque section a `min-height: 100%` et `scroll-snap-align: start`.
  - **`proximity` et non `mandatory`** : une section plus haute que l'écran (beaucoup de machines sous-utilisées dépliées) se fait défiler librement, sans être piégée ; on sent tout de même l'aimantation au passage d'une section à l'autre.
  - Les éléments ignorés restent en bas de la section Électricité.
- **Repère** : un petit sommaire de trois points à droite (`nav` « Sections », liens vers les `h2`, point actif suivi par `IntersectionObserver`), pour savoir où l'on est et sauter d'un bloc à l'autre au clavier.
- **Petits écrans** : sous 560 px de haut, pas d'aimantation ni de hauteur minimale (les sections s'empilent normalement), pour ne pas rendre l'écran inutilisable.
- `prefers-reduced-motion` : le saut par le sommaire est instantané (pas de `behavior: 'smooth'`).
- Le focus après navigation (D-120, `main`) et les régions `role="status"` ne changent pas.

## 2. Recherche dans le bilan (`balance-table`)

- Champ Material « Rechercher un item » dans l'en-tête de la section, filtre sur le nom de l'item (via `CatalogState`, repli sur l'id), sans tenir compte des accents ni de la casse : `searchKey` / `filterByName` de `shared/format/search.ts`, comme l'autocomplétion du planificateur.
- L'ordre du serveur est gardé (D-115). Le filtre remet la pagination à la page 1.
- Aucun résultat : ligne « Aucun item ne correspond à « … ». ». Le nombre de résultats est annoncé dans une région `role="status"` (« 12 items »).

## 3. Pagination selon la hauteur (`balance-table`)

- `mat-paginator` sous le tableau, sans choix de taille de page.
- Lignes par page = place disponible dans la section (hauteur du conteneur du tableau moins en-tête et paginateur) ÷ hauteur d'une ligne, mesurée par un `ResizeObserver` ; au moins 5. La page affichée est gardée au mieux quand la taille change (la première ligne visible reste sur la page).
- La pagination n'apparaît que s'il y a plus d'une page.
- Libellés du paginateur en français (`MatPaginatorIntl` fourni au niveau de la page : « Page suivante », « 1 – 15 sur 48 »…).

## Tests (Vitest, harnesses Material)

- `balance-table` : filtre insensible aux accents et à la casse, ordre gardé, message sans résultat, retour à la page 1, nombre de lignes par page calculé à partir d'une hauteur donnée (calcul isolé dans une fonction pure testée), paginateur absent sur une seule page, libellés français.
- `factory-page` : trois sections avec `scroll-snap-align`, sommaire avec trois liens, barre de dépôt hors de la zone de défilement. Le comportement réel de l'aimantation se vérifie à la main dans le navigateur (jsdom n'a pas de mise en page).

## Documentation

`docs/web/tableau-de-bord.md` : sections plein écran, sommaire, recherche et pagination.
