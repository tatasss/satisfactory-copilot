# Spec — Étape 6 : vue Graphe du plan dans `copilot-web` (D-38 à D-48)

- Statut : **validée le 2026-11-27** (points à confirmer : tous acceptés)
- Une PR : `feat/plan-graph`, depuis `master` @ `9bd70cc` (PR #12 mergée).
- Spec précédente : `.sixth-sense/specs/etape-5-web-front.md`
- Sources :
  - `CONTEXT.md` et `docs/decisions.md`, section « Vue Graphe du plan » : D-38 à D-48, issues du roundtable du 2026-11-27 ;
  - la maquette `docs/design/maquette-v1.pdf`, page 1 ;
  - le contrat `copilot-app/openapi.json` (`PlanResponse`, D-19 à D-21) ;
  - les versions relevées sur npm le 2026-11-27 : `@foblex/flow` **19.4.0**, `@dagrejs/dagre` **3.1.4**, `ngx-vflow` **2.7.0** (repli).

## Objectif

Remplacer l'emplacement « Vue graphe à venir » par le graphe du plan de la maquette : nœuds placés automatiquement en couches, bascule horizontal / vertical, zoom (boutons, Ctrl + molette, pincement), déplacement par glisser du fond, ajustement automatique, mini-carte pour les gros plans, sous-produits en pointillés orange. Le graphe est en **lecture seule** et ne fait **aucun calcul métier** : il montre les nœuds et les liens de `POST /api/plans` (D-19).

## Hors périmètre

- Modifier le contrat de l'API : le front se contente de `PlanResponse` tel quel.
- Déplacer les nœuds à la main, créer ou supprimer des liens, sélectionner un nœud, export en image.
- Mise en page ELK, routage orthogonal fin des liens (D-38).
- Survol ou focus d'un nœud avec détail (entrées, sorties, puissance) : le Tableau reste la vue détaillée (D-45).
- Plusieurs objectifs dans une même requête (l'API le permet, le formulaire non) : la mise en page les gère (D-39), mais rien n'est ajouté au formulaire.

## Dépendances

| Paquet | Version | Rôle |
|--------|---------|------|
| `@foblex/flow` | 19.4.x | rendu, zoom, déplacement, ajustement, mini-carte (D-38) |
| `@foblex/platform`, `@foblex/mediator`, `@foblex/2d`, `@foblex/utils` | versions demandées par le README de 19.4 | paquets compagnons de `@foblex/flow` |
| `@dagrejs/dagre` | 3.1.x | mise en page en couches (D-46) |

- Installation à la main (`npm install`), **sans `ng add`** : pas de thème par défaut de Foblex dans `angular.json` (D-33 : jetons `--mat-sys-*` seulement). Seuls les styles structurels indispensables de Foblex sont importés, dans le `.scss` du composant du graphe.
- Ces paquets ne sont importés que sous `planner/` : ils restent dans le bundle lazy (D-31). Le build ne doit pas dépasser les budgets d'`angular.json` ; si c'est le cas, on relève le budget du bundle initial seulement s'il est touché, ce qui serait un bug.
- `@foblex/flow-dagre-layout` n'est **pas** installé (D-46).

## Tranche G0 — Spike Foblex (garde-fou de D-38), à faire en premier

Un composant `plan-graph` minimal, branché à la place de `graph-placeholder`, avec 3 nœuds et 2 liens en dur, vérifie sur Angular 22 zoneless, dans le navigateur :

1. le rendu de nœuds HTML (composants Angular) aux positions qu'on leur donne, sans `zone.js` ni erreur de console ;
2. **la molette seule laisse défiler la page**, Ctrl + molette zoome autour du pointeur, le pincement zoome ; bornes de zoom 0,2 et 2 ;
3. glisser le fond déplace le graphe ; **les nœuds ne se déplacent pas** et aucun lien ne peut être créé ;
4. l'ajustement à l'écran, appelé par le code au premier affichage (après le rendu), et lecture de l'échelle obtenue (D-43) ;
5. la mini-carte `f-minimap` ;
6. un libellé HTML au milieu d'un lien, et un lien en pointillés stylé par CSS ;
7. les liens suivent-ils les points de passage de dagre ou Foblex trace-t-il ses propres chemins entre les connecteurs (voir G1, points de passage).

Les sélecteurs et API de Foblex sont vérifiés dans `node_modules/@foblex/flow/AI.md` (guide fourni avec la version installée), pas devinés.

**Résultat** consigné dans la PR, point par point. **Si un point bloquant échoue** (1 à 4), le spike est refait avec **ngx-vflow** 2.7 ; si ngx-vflow passe, on garde ngx-vflow, je mets à jour D-38 et je te préviens avant d'aller plus loin. La fonction de mise en page de G1 ne dépend d'aucune des deux bibliothèques. Un échec sur 5 à 7 n'est pas bloquant : il est contourné (par exemple, liens sans points de passage) et signalé.

## Tranche G1 — Mise en page : fonction pure (D-39 à D-41, D-43, D-44, D-46)

### Arborescence (D-31, D-48)

```
planner/results/plan-graph/
  plan-layout.ts           fonction pure PlanResponse + orientation → PlanGraph
  plan-layout.spec.ts
  plan-graph/              composant Foblex (G2)
  graph-node/              un nœud, @switch sur le type (G2)
  graph-toolbar/           barre flottante (G2)
  graph-legend/            légende (G2)
```

`graph-placeholder/` est supprimé.

### Modèle produit (types locaux au graphe, dérivés des types générés)

- `Orientation = 'horizontal' | 'vertical'`.
- `PlanGraph = { nodes: GraphNode[]; edges: GraphEdge[]; width: number; height: number }`.
- `GraphNode`, union discriminée par `kind` :
  - `step` : `id`, `machineName`, `machineCount` (`machines.exact`), `recipeName`, `alternate`, `mainOutput` (`outputs[0]` : item et débit), `objective: boolean` ;
  - `raw` : `id`, `item`, `ratePerMinute` ;
  - `byProduct` : `id`, `item`, `ratePerMinute`, `sinkPointsPerMinute` ;
  - et pour tous : `x`, `y` (coin haut gauche), `width`, `height`.
- `GraphEdge` : `id` (stable, construit sur `from`, `to` et `item`), `from`, `to`, `label` (texte déjà formaté), `byProduct: boolean`, `points` (points de passage de dagre).

### Règles

1. **Nœuds** : un par élément de `steps`, `rawResources` et `byProducts`, avec son `id` du contrat. **Aucun nœud pour `targets`** (D-39).
2. **Liens** : un par élément de `edges`, **sauf ceux dont `to` est un nœud `target:`** (D-39). Un lien dont `from` ou `to` ne correspond à aucun nœud est ignoré (le contrat garantit que ça n'arrive pas ; aucune exception levée dans le rendu).
3. **Objectif** (D-39) : une étape est `objective` si un lien d'`edges` part d'elle vers un nœud `target:`.
4. **Libellé d'un lien** (D-41) : `EdgeDto.item` est un identifiant seul ; le nom et la forme de l'item viennent d'un index construit sur les items dénormalisés de la réponse (`steps[].inputs/outputs`, `rawResources`, `byProducts`, `targets`). Le débit est formaté par `formatRate` (`shared/format/`, unité selon la forme). Le nom de l'item précède le débit (« Câble · 40 /min ») **seulement** s'il diffère du produit principal du nœud de départ (`outputs[0]` d'une étape, item d'une ressource brute) ; un lien vers un nœud `surplus:` ne porte que le débit, et `byProduct = true`.
5. **Tailles fixes** par type de nœud, constantes nommées exportées, et reprises en variables CSS par `graph-node` pour qu'il n'y ait qu'une source : étape et ressource brute **200 × 72 px**, sous-produit **200 × 92 px** (une ligne de plus, D-40). Taille d'un libellé de lien : largeur estimée sur le nombre de caractères (police mono), hauteur 20 px.
6. **dagre** : `Graph({ multigraph: true })` (deux liens entre les mêmes nœuds, un par item, sont possibles), `rankdir` `LR` en horizontal, `TB` en vertical, `nodesep` 32, `ranksep` 80, `edgesep` 16, libellés au centre (`labelpos: 'c'`). Les cycles (boucles de recyclage, eau) sont cassés par dagre lui-même. dagre donne des centres : conversion en coin haut gauche. `width` / `height` du graphe : ceux renvoyés par dagre.
7. **Mini-carte** (D-43) : `showMinimap(fitScale: number): boolean`, vraie si `fitScale < MINIMAP_SCALE_THRESHOLD` (0,6).
8. Fonction **déterministe** (même entrée, même sortie) et sans DOM.

**Critères** (`plan-layout.spec.ts`, sur la réponse d'exemple de 5 Ordinateurs déjà utilisée par les tests de `results`, complétée au besoin) : nœuds attendus, sans `target:` ; lien vers la cible retiré ; étape de l'objectif marquée ; libellé avec ou sans nom d'item ; m³/min pour un fluide ; lien vers un sous-produit en pointillés et sans nom ; deux liens entre deux mêmes nœuds conservés ; un cycle ne fait pas échouer la mise en page ; en horizontal, la ressource brute est à gauche de l'étape objectif, en vertical au-dessus ; aucun chevauchement de nœuds ; règle de la mini-carte autour de 0,6.

## Tranche G2 — Composants (D-40, D-42, D-44, D-48)

### `plan-view` (existant)

- `@case ('graph')` affiche `app-plan-graph` avec `[plan]` et `[orientation]`.
- **Graphe devient la vue par défaut** (la maquette montre Graphe coché ; Tableau l'était seulement parce que le graphe manquait).
- L'orientation est un `signal<Orientation>('horizontal')` de `plan-view` (D-42) : il survit au passage par le Tableau et à un nouveau plan, pas au rechargement de la page.

### `plan-graph`

- Entrées `plan` et `orientation` (`model()` pour que la barre la change) ; `computed` du `PlanGraph` (G1).
- Rendu Foblex : un `graph-node` par nœud aux positions calculées, un lien par `GraphEdge` (avec son libellé au milieu), barre et mini-carte par-dessus. Connecteurs à droite / gauche en horizontal, en bas / en haut en vertical.
- Hauteur de la zone : celle de la maquette sur grand écran (environ 480 px), 360 px sous 600 px ; jamais de défilement horizontal de la page.
- Nœuds non déplaçables, aucune création de lien.

### `graph-node`

`@switch` sur `kind`, trois fichiers séparés, jetons `--mat-sys-*` seulement, nombres en `var(--app-font-mono)`, texte trop long coupé par « … » (avec le texte complet en `title`) :

| Type | Lignes | Couleurs |
|------|--------|----------|
| étape | « Constructeur ×2,67 » (`formatNumber`) ; recette + badge « alt » ; débit de `outputs[0]` | `surface-container-high`, bordure `outline-variant` |
| étape objectif | idem | `primary-container` / `on-primary-container`, bordure `primary` (D-39) |
| ressource brute | item ; « Ressource brute » ; débit | `secondary-container` / `on-secondary-container` |
| sous-produit | « Sous-produit → AWESOME Sink » ; item ; débit ; « N points/min » | `tertiary-container` / `on-tertiary-container`, bordure en pointillés `tertiary` (D-40) |

Les liens normaux sont en `outline`, les liens vers un sous-produit en pointillés `tertiary`, avec une flèche à l'arrivée.

### `graph-toolbar` (D-42)

Barre flottante en haut à droite de la zone : `mat-icon-button` − / + / « Ajuster » (icônes `zoom_out`, `zoom_in`, `fit_screen`, `aria-label` et `matTooltip` en français), séparateur, `mat-button-toggle-group` « Orientation » avec deux icônes (horizontal / vertical, `aria-label`). Sorties : `zoomIn`, `zoomOut`, `fit` ; orientation en `model()`.

### `graph-legend`

Sous la zone, comme la maquette : Ressource brute, Machine (nombre à pleine horloge), Objectif, Sous-produit → AWESOME Sink, avec les pastilles aux couleurs des nœuds.

**Critères** (TestBed, harnesses Material) : Graphe affiché par défaut ; bascule vers le Tableau puis retour ; un nœud de chaque type avec son texte (×2,67, badge alt, points/min) et sa classe (objectif, sous-produit) ; la barre émet zoom avant, zoom arrière et ajuster ; changer l'orientation met à jour le `model` et survit au passage par le Tableau ; légende complète. Les positions réelles ne sont pas testées dans jsdom (G1 les couvre).

## Tranche G3 — Interactions, cadrage, accessibilité (D-43, D-45, D-47)

- **Molette et pincement** (D-45) : comme validé par G0 ; zoom entre 0,2 et 2.
- **Clavier** : la zone du graphe a `tabindex="0"` et un focus visible ; flèches = déplacement de 40 px, `+` / `=` et `−` = zoom, `0` = ajuster ; les touches n'agissent que si la zone a le focus et ne font pas défiler la page.
- **`aria-label` de la zone** : « Graphe du plan, N étape(s). Le détail est dans la vue Tableau. » (N = `steps.length`) ; la mini-carte est `aria-hidden="true"` ; la barre est atteignable au clavier.
- **Ajustement** (D-47) : après le rendu du premier affichage, à chaque nouveau `plan` (même référence relancée comprise), à chaque bascule d'orientation et au clic sur Ajuster. Chaque ajustement relit l'échelle obtenue et réévalue `showMinimap` (D-43). Le retour depuis le Tableau recrée le composant, donc repart d'un ajustement.
- **Calcul en cours** (D-36, D-47) : le graphe reste affiché, atténué par `plan-view` comme aujourd'hui, sans changer de cadrage.
- **Plan partiel** (422) : affiché comme un plan (D-36), rien de spécifique.

**Critères** : tests de composants : les touches au focus appellent zoom, déplacement et ajustement (l'API Foblex étant enveloppée dans une petite façade du composant, que le test observe) ; un nouveau `plan` et une bascule d'orientation déclenchent un ajustement ; `aria-label` avec le nombre d'étapes ; mini-carte présente ou absente selon l'échelle fournie par la façade.

## Fin de la fonctionnalité

1. Dans `copilot-web/` : lint, tests et build passent (en silencieux, erreurs seules). `./mvnw -q verify` n'est pas concerné (aucun fichier Java touché).
2. Vérification manuelle dans le navigateur, back-end sur les vraies données (`SATISFACTORY_DOCS_DIR`) : 5 Ordinateurs (comparé à la maquette), un plan avec alternative (badge alt), un plan avec sous-produit, un gros plan (100 000 Ordinateurs/min : mini-carte, lisibilité), un plan avec boucle (eau ou recyclage), les deux orientations, Ctrl + molette et molette seule, clavier, écran étroit. Captures dans la PR.
3. Dylan Dog **une seule fois**, sur toute la PR, puis code review et traitement des retours.
4. `copilot-web/CLAUDE.md` : une section « Vue Graphe » (Foblex sans thème par défaut, mise en page maison, tailles de nœud partagées avec le SCSS).
5. PR `feat/plan-graph` : résumé de la spec, choix faits (D-38 à D-48, résultat du spike G0), résultat de la review. Les limites acceptées vont dans les points ouverts de `CONTEXT.md`.

## Points confirmés à la validation (2026-11-27)

- **Graphe par défaut** sur la bascule Graphe / Tableau (maquette), au lieu du Tableau.
- **Tailles fixes** des nœuds : 200 × 72 px (200 × 92 pour un sous-produit), texte coupé par « … ».
- **Hauteur de la zone** du graphe : environ 480 px, 360 px sous 600 px de large.
- **Repli ngx-vflow** décidé par moi si le spike échoue, avec un message avant de continuer, plutôt qu'un arrêt pour te demander.
