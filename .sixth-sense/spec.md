# Spec — « Mon usine » en accordéon avec résumés (feat/factory-accordion)

- Statut : **validée le 2026-11-30** (section refermable : choix de l'utilisateur)
- Depuis `master` @ `872f577` (PR #49 mergée : sections plein écran, recherche et pagination du bilan).
- **Fonctionnalité** (plus de 3 fichiers, aucune logique métier) : `copilot-web/src/app/factory/` et la doc. Revues Dylan Dog puis Opus à la fin.

## Objectif

Voir l'état de toute l'usine d'un coup d'œil, sans rien faire défiler : les trois sections deviennent un accordéon dont les en-têtes restent toujours visibles avec un résumé chiffré ; une seule section est ouverte à la fois et prend toute la hauteur restante. Remplace la section par écran avec aimantation de la PR #49.

## 1. Accordéon (`factory-page`)

- `mat-accordion` (non `multi`) de trois `mat-expansion-panel` : « Bilan par item », « Machines arrêtées ou sous-utilisées », « Électricité ». Le bilan est ouvert à l'arrivée d'un rapport.
- Ouvrir une section referme la précédente. Les en-têtes repliés restent empilés en haut et en bas de la section ouverte ; la section ouverte prend toute la hauteur restante (flex), sans défilement de la fenêtre.
- **Une section se referme** en recliquant son en-tête. Toutes refermées, les trois en-têtes et leurs résumés forment la vue d'ensemble de l'usine.
- **Le résumé n'apparaît que sur un en-tête replié** : ouvert, l'en-tête ne montre que le titre (le détail est dessous) ; refermé, le résumé réapparaît.
- **Section ouverte plus haute que la place** (machines sous-utilisées dépliées) : elle défile à l'intérieur de son panneau, en-têtes toujours visibles.
- **Retirés** : l'aimantation (`scroll-snap`), le sommaire de trois points et son `IntersectionObserver`, la région `.sections` défilante. Gardés : la barre de dépôt compacte fixe, le dépôt n'importe où sur la page, la requête de conteneur pour les fenêtres très basses (sous le seuil de 482 px de zone, les panneaux s'empilent et c'est l'accordéon qui défile, pas la page), l'impression.
- Au clavier : les en-têtes sont les boutons de `mat-expansion-panel` (Entrée, Espace) ; le focus reste sur l'en-tête ouvert.

## 2. Résumés dans les en-têtes

Calculés dans le composant (`computed`, fonctions pures de `shared/format/` testées), à partir du rapport ; nombres en `var(--app-font-mono)`.

- **Bilan par item** : « N items en déficit » (net < 0 après arrondi affiché, production connue), sinon « Aucun item en déficit » ; et « M en production inconnue » s'il y en a.
- **Machines arrêtées ou sous-utilisées** : « N machines » (somme des `count` des groupes) et la plus grosse perte (« −540 m³/min d'Eau », groupe en tête du tri du serveur), sinon « Toutes les machines tournent ».
- **Électricité** : l'écart signé (« +405 MW », en `--mat-sys-error` s'il est négatif) et « 1 030 produits / 625 consommés ».

## 3. Bilan et pagination

- Le bilan garde sa recherche et sa pagination ; la hauteur disponible est celle du panneau ouvert. Le `ResizeObserver` recalcule à l'ouverture du panneau ; un panneau replié (hauteur 0) ne recalcule pas (garde la taille d'avant au lieu du repli à 15).
- Impression : tous les panneaux s'impriment ouverts (le contenu replié de `mat-expansion-panel` est forcé visible en `@media print`), bilan complet comme aujourd'hui.

## Tests (Vitest, harnesses Material)

- Accordéon : bilan ouvert au départ, ouvrir une section ferme l'autre, une section ouverte se referme sur son en-tête, toutes refermées possible ; résumé visible seulement sur un en-tête replié.
- Résumés : chaque cas (déficit / aucun, production inconnue, aucune machine sous-utilisée, écart négatif en erreur), fonctions de format testées à part.
- Bilan : pas de recalcul quand le panneau est replié.
- Les anciens tests de l'aimantation et du sommaire sont retirés.
- Vérification à la main dans le navigateur à 1280×800 et 1366×768 : aucun défilement de la fenêtre, bilan sans défilement interne, résumés corrects.

## Documentation

`docs/web/tableau-de-bord.md` (accordéon, résumés, ce qui est retiré) ; `docs/points-ouverts/web.md` : retirer les notes devenues sans objet (molette hors zone, point du sommaire de 24 px, point « Électricité » en bas de défilement).

## Choix validés

1. Une section se referme ; refermée, son résumé réapparaît.
2. Bilan ouvert par défaut (santé principale de la production).
3. Résumés de la section 2.
