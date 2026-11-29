# CONTEXT — Satisfactory Copilot

Langage du domaine et index des décisions. Chaque décision porte un identifiant `D-xx`
qu'on retrouve dans le code ; l'index en donne le sujet en une ligne, la règle est dans `docs/decisions.md`.
Le détail est dans `docs/`, à lire seulement quand on en a besoin :
- [`docs/decisions.md`](docs/decisions.md) : texte complet de D-01 à D-107 (et la révision de D-04) ;
- [`docs/points-ouverts.md`](docs/points-ouverts.md) : questions de conception à trancher et limites connues ;
- [`docs/premortem-solveur.md`](docs/premortem-solveur.md) : risques R-01 à R-11 et leurs mitigations ;
- [`docs/historique.md`](docs/historique.md) : points ouverts clos (graphe D-87 à D-93 et D-103 à D-107, T6, T8, étape 3) ;
- [`docs/adr/`](docs/adr/) : ADR.

## Glossaire

### Données du jeu (`copilot-domain`)
- **Item** : ressource brute, pièce ou fluide, identifié par son nom de classe du jeu (`Desc_Plastic_C`).
- **Recette** : transformation à 100 % d'horloge, réalisée dans une seule machine. Elle peut avoir plusieurs produits.
- **Recette alternative** : recette débloquée par un disque dur (schematic `EST_Alternate`).
- **ItemAmount** : quantité **par cycle** de recette.
- **Rate** : débit **par minute**, qui peut être négatif quand il s'agit d'un bilan net.
- **Ressource brute** : item extrait de la carte (minerais, eau, pétrole, gaz, SAM). Elle est identifiée explicitement par la native class `FGResourceDescriptor` et **ne se déduit pas** du graphe des recettes, car le Converter et l'Unpackage en produisent (D-09).
- **Sinkable** : l'item peut être détruit dans l'AWESOME Sink. C'est un attribut explicite de l'`Item`, distinct de `sinkPoints`. Il vaut vrai si et seulement si l'item est **solide et rapporte des points** (S2-2). Aucun fluide n'est sinkable.
- **Schematic** : déblocage du jeu (milestone, recherche MAM, alternative par disque dur…). Il rend disponibles une ou plusieurs recettes.
- **Recherche du MAM** : schematic de type MAM, rangé dans un arbre (Soufre, Catérium…). Le joueur coche celles qu'il a faites, une à une, sans déduction des prérequis (D-94) ; seules celles qui débloquent une recette de production sont proposées (D-95).
- **Progression** : l'ensemble des schematics débloqués par le joueur, **fermé sur les accords** : un schematic débloqué rend aussi débloqués ceux qu'il accorde (`Schematic.grantedSchematics`, 130 liens réels, ex. 9-1 → 9-1-1 qui porte le Converter). Une recette est **disponible** si au moins un schematic de cette fermeture la débloque.
- **Source libre** : ressource brute qu'aucune recette synthétique ne produit (`GameCatalog.freeSources()`, 12 réelles). Ce sont les variables d'extraction sans coût du solveur, bornées par D-08b. L'eau n'en fait pas partie (D-09).
- **Recette synthétique** : recette générée par l'adaptateur, absente des fichiers du jeu (`Recipe.synthetic()`). La seule est `Synthetic_WaterExtraction_C`, l'extracteur d'eau : 120 m³/min à 20 MW, avec la provenance de l'extracteur.

### Solveur (`copilot-solver`, en conception)
- **Objectif** : débit cible d'un ou plusieurs items, par exemple 10 `Desc_Computer_C`/min.
- **Sous-produit** : produit secondaire d'une recette (ex. Heavy Oil Residue du Plastic). Le solveur peut le réutiliser dans la chaîne ou le laisser en surplus.
- **Plan de production** : la solution, c'est-à-dire un nombre de machines (fractionnaire) par recette retenue, présenté sous forme de **graphe de flux**.
- **Graphe de flux** : les nœuds sont des recettes ou des ressources, les arcs sont des débits d'items. C'est un graphe et non un arbre, parce que les boucles (recyclage, eau) et les sous-produits partagés existent.
- **Critère** : grandeur que le solveur cherche à minimiser (ressources pondérées, MW, machines…).
- **Poids de rareté** : coût attribué à une unité extraite d'une ressource brute. L'eau a un poids proche de 0.
- **Plafond** : débit maximal d'extraction d'une ressource brute.
- **λ (facteur d'échelle)** : fraction (ou multiple, en mode maximiser) de l'objectif effectivement atteinte (D-13, D-14).

### Serveur MCP (`copilot-application`, `copilot-mcp`, en conception)
- **Cas d'usage** : orchestration sans Spring partagée par les adaptateurs entrants (`PlanningUseCase`, `CatalogQueries` dans `copilot-application`, D-64).
- **PlanQuery** : demande de plan neutre vis-à-vis du protocole (cibles, mode, palier, alternatives, plafonds), traduite en `PlanRequest` du solveur.
- **Plafond saisi** (`resourceLimits`) : débit maximal d'une source libre fourni par l'appelant, à la place du maximum de la carte (D-08b, D-59).
- **Outil MCP** : opération que l'IA appelle (`search_items`, `list_alternate_recipes`, `plan_production`, D-59), via le transport stdio (D-61).

## Décisions (index)

| ID | Résumé |
|----|--------|
| D-01 | Solveur en programmation linéaire, plan livré en graphe de flux ([ADR 0001](docs/adr/0001-solveur-lp-et-graphe-de-flux.md)). |
| D-02 | Objectif multi-critères configurable (ressources pondérées, MW, machines). |
| D-03 | Combinaison lexicographique, un LP par critère, optimum figé avec tolérance ε. |
| D-04 | Politique de surplus par item (AUTORISÉ / INTERDIT / PÉNALISÉ), défaut selon `Item.sinkable` (révisée). |
| D-05 | Recettes disponibles déduites de la progression (schematics) dès la v1. |
| D-06 | Progression lisible plus tard depuis la sauvegarde (`copilot-savegame`). |
| D-07 | v1 : progression saisie, preset « jusqu'au palier N ». |
| D-08 | Plafonds = débit d'extraction réel de la sauvegarde (hors v1). |
| D-08b | v1 : plafonds saisis, repli sur la table des maxima de la carte (`map-maxima.json`). |
| D-09 | `Item.rawResource` explicite ; eau en recette synthétique, autres ressources = sources libres. |
| D-10 | Puissance portée par `Recipe`, intervalle [min, max] MW ; base choisie par l'appelant. |
| D-11 | LP continu ; proposition « ⌈n⌉ machines à x % » et puissance cadencée. |
| D-12 | Moteur LP ojAlgo, seulement dans `copilot-solver`. |
| D-13 | Objectif infaisable → LP de λ, plan à λ·objectif et goulots. |
| D-14 | Cibles multiples, modes FIXED et MAXIMISE. |
| D-15 | Ordre des travaux : adaptateur → domaine → solveur. |
| D-16 | Vérificateur de plan indépendant du LP + tests de référence (mitige R-01). |
| D-17 | `POST /api/plans` : cibles, alternatives cochées une à une, palier. |
| D-18 | Sous-produits : politique de surplus par défaut, donc sinkables ; `allowSurplus` en v2. |
| D-19 | Réponse : listes à `id` stable + `edges` + `summary`, nombres bruts. |
| D-20 | Produit principal = `outputs[0]` ; débits bruts par étape, arcs nets. |
| D-21 | Ordre des `steps` par distance à l'objectif, non reliées en fin. |
| D-22 | Erreurs en ProblemDetail (400, 422, 500). |
| D-23 | `GET /api/items` et `GET /api/alternate-recipes`. |
| D-24 | Chargement du catalogue au démarrage, port `CatalogSource`, échec en français. |
| D-25 | Versions : Spring Boot 4.2.0, springdoc 3.2.1, Jackson 3 seul. |
| D-26 | Structure et tests de `copilot-app`. |
| D-27 | CORS et Swagger. |
| D-28 | Contrat OpenAPI commité dans `copilot-app`, écrit et vérifié par un test ; le front génère son client depuis ce fichier. |
| D-29 | Client HTTP généré par `@hey-api/openapi-ts` (types, HttpClient, httpResource), non commité ; repli `openapi-typescript` si incompatible. |
| D-30 | État en signals seuls : service d'écran `PlannerState`, plan calculé au clic ; pas de store NgRx en v1. Le catalogue est dans `CatalogState` (D-85). |
| D-31 | Dossiers par fonctionnalité (`api`, `shell`, `planner` en lazy, `shared`) ; un dossier et trois fichiers .ts/.html/.scss par composant. |
| D-32 | Formulaire en Signal Forms, validation alignée sur D-17, erreurs 400 affichées sur le champ. |
| D-33 | Thème Material prêt à l'emploi `cyan-orange` (sombre), jetons `--mat-sys-*`, Roboto Mono pour les nombres. |
| D-34 | Switch = alternatives actives ; chips = alternatives de l'objectif et des items du dernier plan, plus un champ pour ajouter les autres. |
| D-35 | Correspondance réponse → écran (cartes, alerte, tableau), pluriel entre parenthèses, puissance cadencée « à l'horloge proposée », sans bouton « ? ». |
| D-36 | Chargement et erreurs : ProblemDetail par cas, plan partiel du 422 affiché comme un plan sous un bandeau « N % du débit ». |
| D-37 | CI front séparée (déclenchée aussi par le contrat), `maven.yml` ignore le front, aucun check obligatoire ; Vitest + harnesses Material, pas d'e2e. |
| D-38 | Vue Graphe avec Foblex Flow (`@foblex/flow`) et une mise en page dagre (révisée par D-46) ; ngx-vflow, Cytoscape.js et ELK écartés. |
| D-39 | Objectif : pas de nœud `target:` dans le graphe ; l'étape qui l'alimente est surlignée « Objectif » (couleur primaire). |
| D-40 | Sous-produit : nœud et lien en pointillés orange (`tertiary`), titre « Sous-produit → AWESOME Sink », item, débit et points/min. |
| D-41 | Libellé de lien : le débit, précédé de l'item quand ce n'est pas le produit principal du nœud de départ ; place réservée par dagre. |
| D-42 | Barre flottante du graphe : − / + / Ajuster et bascule horizontal / vertical. |
| D-43 | Mini-carte en bas à droite, affichée quand l'ajustement à l'écran descend sous l'échelle 0,6 ; décidée à chaque ajustement, pas à chaque zoom. |
| D-44 | Nœud d'étape : « Machine ×exact », nom de la recette + badge « alt », débit de `outputs[0]` ; nœud de ressource brute comme la maquette. |
| D-45 | Zoom et déplacement du graphe : Ctrl + molette, pincement, glisser, clavier ; le Tableau en équivalent accessible. |
| D-46 | Mise en page par une fonction pure maison avec `@dagrejs/dagre`, tailles de nœud fixes. |
| D-47 | Cadrage : graphe atténué pendant un calcul, réajusté à chaque nouveau plan. |
| D-48 | Livraison de la vue Graphe (`feat/plan-graph`, spike Foblex). |
| D-49 | Données du jeu montées en lecture seule, jamais copiées dans l'image. |
| D-50 | Image sur `eclipse-temurin:25-jre-alpine`, jar Spring Boot en couches ; jlink et image native écartés. |
| D-51 | Démarrage non optimisé ; healthcheck Actuator, `MaxRAMPercentage=50`, `mem_limit: 512m`. |
| D-52 | **Révisée par D-57.** Front assemblé dans le Dockerfile. |
| D-53 | Actuator : `health` seul, sans détails, sondes liveness/readiness, même port 8080. |
| D-54 | Image : CORS vide, `forward-headers-strategy=native` (proxy HTTPS) ; Swagger actif, coupable par variable. |
| D-55 | `compose.yaml` : ports sur `127.0.0.1`, volume des données en lecture seule, non-root (ajusté par D-57). |
| D-56 | CI `docker.yml` : build sans push et test de fumée du compose sur la fixture (ajusté par D-57). |
| D-57 | Deux conteneurs `back` (API, 8091) et `front` (nginx, 8090) ; révise D-52. |
| D-58 | Serveur MCP : module `copilot-mcp` sans Spring, cas d'usage partagés dans `copilot-application`. |
| D-59 | Outils MCP : `search_items`, `list_alternate_recipes`, `plan_production`. |
| D-60 | MAXIMISE et `resourceLimits` d'abord dans le MCP seul (étendu par D-70 à D-79). |
| D-61 | Transport MCP stdio seulement, logs sur stderr ; HTTP en piste v2 avec le déploiement serveur. |
| D-62 | SDK MCP Java officiel (Jackson 3), repli JSON-RPC écrit à la main. |
| D-63 | Réponses MCP : JSON compact, statuts OPTIMAL / PARTIAL / UNBOUNDED, `isError`. |
| D-64 | Contenu de `copilot-application` : `CatalogSource`, `PlanningUseCase`, validation, `CatalogQueries`. |
| D-65 | Livraison MCP : jar shade, `.mcp.json` commité, tests stdio de bout en bout, pas d'image Docker. |
| D-66 | Polices et icônes embarquées dans le build, sans Google Fonts. |
| D-67 | nginx : fichiers hachés d'Angular en `public, max-age=31536000, immutable` (pas sur un 404), le reste en `no-cache`. |
| D-68 | Accessibilité pendant un calcul : opacité 0,75 et région `role="status"`. |
| D-69 | Liste des chips d'alternatives repliée sur les 6 premières. |
| D-70 | MAXIMISE et `resourceLimits` dans le REST puis le front (deux PR). |
| D-71 | `PlanRequestDto` : `mode` et `resourceLimits`, facultatifs. |
| D-72 | `PlanResponse` : `mode`, `scale` (λ) et `bottlenecks` toujours à la racine. |
| D-73 | `Unbounded` en MAXIMISE : 422 `/problems/unbounded-plan`, « Production illimitée ». |
| D-74 | `GET /api/resources` : sources libres plafonnables et maximum de la carte. |
| D-75 | Plafond saisi borné à 1e6 /min (REST et MCP). |
| D-76 | Front : bascule « Débit fixe » / « Maximiser » en tête du panneau Objectif (révisé par D-80, D-81). |
| D-77 | Front : section repliable « Mes ressources » pour les plafonds. |
| D-78 | Front : carte de tête en Maximiser (révisé par D-80). |
| D-79 | Front : variante `unbounded` de `Problem`, bouton « Passer en débit fixe ». |
| D-80 | Front : en Maximiser, objectif masqué (proportion 1), carte « Débit maximal » ; révise D-76 et D-78. |
| D-81 | Front : changer de mode soumet le formulaire si un plan a déjà été demandé. |
| D-82 | Front : `formatQuantity` garde deux chiffres significatifs sous 0,01. |
| D-83 | Front : chaque plafond décrit par `aria-describedby` (consigne et maximum de la carte). |
| D-84 | Front : composant `resource-limits` extrait du panneau Objectif. |
| D-85 | Front : catalogue déplacé de `PlannerState` vers `CatalogState`. |
| D-86 | Front : `PlannerState.scale` retiré. |
| D-87 | Graphe : liens sur le tracé de dagre, libellés en nœuds Foblex. |
| D-88 | Graphe : réajustement 150 ms après un changement de taille de la zone. |
| D-89 | Front : `scrollbar-gutter: stable` pour ne pas réajuster le graphe. |
| D-90 | Graphe : largeur des libellés de lien mesurée au canvas. |
| D-91 | Graphe : bouton bascule « Mini-carte » et touche `m` (révisé par D-93). |
| D-92 | Front : vue du plan dans un bloc `@defer` préchargé au repos. |
| D-93 | Graphe : bouton « Mini-carte » toujours présent, inactif mais focalisable quand elle n'est pas proposée. |
| D-94 | Recherches du MAM cochées une à une, sans déduction des prérequis. |
| D-95 | Recherches du MAM proposées : celles qui débloquent une recette de production. |
| D-96 | Arbre d'une recherche du MAM déduit du nom de classe, noms français écrits à la main. |
| D-97 | Une recherche du MAM cochée rend utilisables ses recettes, alternatives comprises. |
| D-98 | Recherches du MAM livrées en deux PR : back, puis front. |
| D-99 | Front : section repliable « Recherches du MAM », cases groupées par arbre. |
| D-100 | Front : alternatives accordées par une recherche cochée, dans un groupe de chips à part, surlignées. |
| D-101 | Front : une case par recherche du MAM, avec les recettes qu'elle débloque. |
| D-102 | Front : arbres du MAM repliables, repliés au départ, avec le nombre de cases cochées. |
| D-103 | Front : « Réessayer » de la vue du plan garde le formulaire (`sessionStorage`) et ne dit plus « Plan calculé ». |
| D-104 | Graphe : police des libellés attendue (1 s au plus) avant la première mise en page, graphe jamais recréé. |
| D-105 | Front : item de l'objectif choisi par son id, nom ambigu refusé. |
| D-106 | Front : erreurs de champ du serveur levées à chaque soumission. |
| D-107 | REST : schémas de requête OpenAPI détectés depuis les `requestBody`. |

Risques du premortem du solveur (R-01 à R-11) : voir [`docs/premortem-solveur.md`](docs/premortem-solveur.md).

## Points ouverts

Questions de conception à trancher et limites connues : [`docs/points-ouverts.md`](docs/points-ouverts.md).
