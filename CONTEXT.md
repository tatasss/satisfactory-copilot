# CONTEXT — Satisfactory Copilot

Langage du domaine et index des décisions. Chaque décision porte un identifiant `D-xx`
qu'on retrouve dans le code ; l'index en donne le sujet en une ligne, la règle est dans `docs/decisions/D-xx.md`.
Le détail est dans `docs/`, à lire seulement quand on en a besoin :
- [`docs/decisions/`](docs/decisions/README.md) : une décision par fichier, `D-xx.md` (D-01 à D-138, révision de D-04 dans son fichier) ;
- [`docs/points-ouverts.md`](docs/points-ouverts.md) : sommaire des questions à trancher et des limites connues, un fichier par thème (conception, solveur, REST et MCP, client, conteneurisation) ;
- [`docs/premortem-solveur.md`](docs/premortem-solveur.md) : risques R-01 à R-11 et leurs mitigations ;
- [`docs/historique.md`](docs/historique.md) : points ouverts clos (graphe D-87 à D-93 et D-103 à D-107, formulaire D-108, finitions D-109 et D-110, MCP D-111 et D-113, diagnostic du MAM D-112, T6, T8, étape 3) ;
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
- **Outil MCP** : opération que l'IA appelle (`search_items`, `list_alternate_recipes`, `list_mam_research`, `plan_production`, D-59, D-95), via le transport stdio (D-61).
- **Catalogue d'outils** : les outils du copilote décrits sans protocole (nom, description, schémas, fonction) dans `copilot-application`, traduits par chaque adaptateur : le serveur MCP, l'assistant de « Mon usine » (D-129).

### Tableau de bord des usines (en conception)
- **Relevé d'usine** : document neutre extrait de la sauvegarde dans le navigateur, indépendant de la bibliothèque de lecture : les machines (classe, recette, horloge, productivité mesurée, position, référence du nœud de ressource) et les schematics achetés. Seule donnée de la sauvegarde envoyée au back (D-114).
- **Assistant de « Mon usine »** : chat de diagnostic en lecture seule sur une usine (D-126), servi par le back via l'API Claude. Il reçoit le **condensé** du rapport d'usine (texte stable, D-128) et des **outils** : ceux du catalogue, une variante de `plan_production` liée à la progression de la sauvegarde (D-130, D-138) et `factory_machines` pour le détail d'un groupe.

## Décisions (index)

| ID | Résumé |
|----|--------|
| [D-01](docs/decisions/D-01.md) | Solveur en programmation linéaire, plan livré en graphe de flux ([ADR 0001](docs/adr/0001-solveur-lp-et-graphe-de-flux.md)). |
| [D-02](docs/decisions/D-02.md) | Objectif multi-critères configurable (ressources pondérées, MW, machines). |
| [D-03](docs/decisions/D-03.md) | Combinaison lexicographique, un LP par critère, optimum figé avec tolérance ε. |
| [D-04](docs/decisions/D-04.md) | Politique de surplus par item (AUTORISÉ / INTERDIT / PÉNALISÉ), défaut selon `Item.sinkable` (révisée). |
| [D-05](docs/decisions/D-05.md) | Recettes disponibles déduites de la progression (schematics) dès la v1. |
| [D-06](docs/decisions/D-06.md) | Progression lisible plus tard depuis la sauvegarde. Révisée par D-114 (pas de `copilot-savegame`). |
| [D-07](docs/decisions/D-07.md) | v1 : progression saisie, preset « jusqu'au palier N ». |
| [D-08](docs/decisions/D-08.md) | Plafonds = débit d'extraction réel de la sauvegarde (hors v1). |
| [D-08b](docs/decisions/D-08b.md) | v1 : plafonds saisis, repli sur la table des maxima de la carte (`map-maxima.json`). |
| [D-09](docs/decisions/D-09.md) | `Item.rawResource` explicite ; eau en recette synthétique, autres ressources = sources libres. |
| [D-10](docs/decisions/D-10.md) | Puissance portée par `Recipe`, intervalle [min, max] MW ; base choisie par l'appelant. |
| [D-11](docs/decisions/D-11.md) | LP continu ; proposition « ⌈n⌉ machines à x % » et puissance cadencée. |
| [D-12](docs/decisions/D-12.md) | Moteur LP ojAlgo, seulement dans `copilot-solver`. |
| [D-13](docs/decisions/D-13.md) | Objectif infaisable → LP de λ, plan à λ·objectif et goulots. |
| [D-14](docs/decisions/D-14.md) | Cibles multiples, modes FIXED et MAXIMISE. |
| [D-15](docs/decisions/D-15.md) | Ordre des travaux : adaptateur → domaine → solveur. |
| [D-16](docs/decisions/D-16.md) | Vérificateur de plan indépendant du LP + tests de référence (mitige R-01). |
| [D-17](docs/decisions/D-17.md) | `POST /api/plans` : cibles, alternatives cochées une à une, palier. |
| [D-18](docs/decisions/D-18.md) | Sous-produits : politique de surplus par défaut, donc sinkables ; `allowSurplus` en v2. |
| [D-19](docs/decisions/D-19.md) | Réponse : listes à `id` stable + `edges` + `summary`, nombres bruts. |
| [D-20](docs/decisions/D-20.md) | Produit principal = `outputs[0]` ; débits bruts par étape, arcs nets. |
| [D-21](docs/decisions/D-21.md) | Ordre des `steps` par distance à l'objectif, non reliées en fin. |
| [D-22](docs/decisions/D-22.md) | Erreurs en ProblemDetail (400, 422, 500). |
| [D-23](docs/decisions/D-23.md) | `GET /api/items` et `GET /api/alternate-recipes`. |
| [D-24](docs/decisions/D-24.md) | Chargement du catalogue au démarrage, port `CatalogSource`, échec en français. Révisée par D-113. |
| [D-25](docs/decisions/D-25.md) | Versions : Spring Boot 4.2.0, springdoc 3.2.1, Jackson 3 seul. |
| [D-26](docs/decisions/D-26.md) | Structure et tests de `copilot-app`. |
| [D-27](docs/decisions/D-27.md) | CORS et Swagger. |
| [D-28](docs/decisions/D-28.md) | Contrat OpenAPI commité dans `copilot-app`, écrit et vérifié par un test ; le front génère son client depuis ce fichier. |
| [D-29](docs/decisions/D-29.md) | Client HTTP généré par `@hey-api/openapi-ts` (types, HttpClient, httpResource), non commité ; repli `openapi-typescript` si incompatible. |
| [D-30](docs/decisions/D-30.md) | État en signals seuls : service d'écran `PlannerState`, plan calculé au clic ; pas de store NgRx en v1. Le catalogue est dans `CatalogState` (D-85). |
| [D-31](docs/decisions/D-31.md) | Dossiers par fonctionnalité (`api`, `shell`, `planner` en lazy, `shared`) ; un dossier et trois fichiers .ts/.html/.scss par composant. |
| [D-32](docs/decisions/D-32.md) | Formulaire en Signal Forms, validation alignée sur D-17, erreurs 400 affichées sur le champ. |
| [D-33](docs/decisions/D-33.md) | Thème Material prêt à l'emploi `cyan-orange` (sombre), jetons `--mat-sys-*`, Roboto Mono pour les nombres ; noir sur blanc à l'impression. |
| [D-34](docs/decisions/D-34.md) | Switch = alternatives actives ; chips = alternatives de l'objectif et des items du dernier plan, plus un champ pour ajouter les autres. |
| [D-35](docs/decisions/D-35.md) | Correspondance réponse → écran (cartes, alerte, tableau), pluriel entre parenthèses, puissance cadencée « à l'horloge proposée », sans bouton « ? ». |
| [D-36](docs/decisions/D-36.md) | Chargement et erreurs : ProblemDetail par cas, plan partiel du 422 affiché comme un plan sous un bandeau « N % du débit ». |
| [D-37](docs/decisions/D-37.md) | CI front séparée (déclenchée aussi par le contrat), `maven.yml` ignore le front, aucun check obligatoire ; Vitest + harnesses Material, pas d'e2e. |
| [D-38](docs/decisions/D-38.md) | Vue Graphe avec Foblex Flow (`@foblex/flow`) et une mise en page dagre (révisée par D-46) ; ngx-vflow, Cytoscape.js et ELK écartés. |
| [D-39](docs/decisions/D-39.md) | Objectif : pas de nœud `target:` dans le graphe ; l'étape qui l'alimente est surlignée « Objectif » (couleur primaire). |
| [D-40](docs/decisions/D-40.md) | Sous-produit : nœud et lien en pointillés orange (`tertiary`), titre « Sous-produit → AWESOME Sink », item, débit et points/min. |
| [D-41](docs/decisions/D-41.md) | Libellé de lien : le débit, précédé de l'item quand ce n'est pas le produit principal du nœud de départ ; place réservée par dagre. |
| [D-42](docs/decisions/D-42.md) | Barre flottante du graphe : − / + / Ajuster et bascule horizontal / vertical. |
| [D-43](docs/decisions/D-43.md) | Mini-carte en bas à droite, affichée quand l'ajustement à l'écran descend sous l'échelle 0,6 ; décidée à chaque ajustement, pas à chaque zoom. |
| [D-44](docs/decisions/D-44.md) | Nœud d'étape : « Machine ×exact », nom de la recette + badge « alt », débit de `outputs[0]` ; nœud de ressource brute comme la maquette. |
| [D-45](docs/decisions/D-45.md) | Zoom et déplacement du graphe : Ctrl + molette, pincement, glisser, clavier ; le Tableau en équivalent accessible. |
| [D-46](docs/decisions/D-46.md) | Mise en page par une fonction pure maison avec `@dagrejs/dagre`, tailles de nœud fixes. |
| [D-47](docs/decisions/D-47.md) | Cadrage : graphe atténué pendant un calcul, réajusté à chaque nouveau plan. |
| [D-48](docs/decisions/D-48.md) | Livraison de la vue Graphe (`feat/plan-graph`, spike Foblex). |
| [D-49](docs/decisions/D-49.md) | Données du jeu montées en lecture seule, jamais copiées dans l'image. |
| [D-50](docs/decisions/D-50.md) | Image sur `eclipse-temurin:25-jre-alpine`, jar Spring Boot en couches ; jlink et image native écartés. |
| [D-51](docs/decisions/D-51.md) | Démarrage non optimisé ; healthcheck Actuator, `MaxRAMPercentage=50` dans l'`ENTRYPOINT`, `mem_limit: 512m`. |
| [D-52](docs/decisions/D-52.md) | **Révisée par D-57.** Front assemblé dans le Dockerfile. |
| [D-53](docs/decisions/D-53.md) | Actuator : `health` seul, sans détails ni espace disque, sondes liveness/readiness, même port 8080. |
| [D-54](docs/decisions/D-54.md) | Image : CORS vide, `forward-headers-strategy=native` (proxy HTTPS) ; Swagger actif, coupable par variable. |
| [D-55](docs/decisions/D-55.md) | `compose.yaml` : ports sur `127.0.0.1`, volume des données en lecture seule, non-root (ajusté par D-57). |
| [D-56](docs/decisions/D-56.md) | CI `docker.yml` : build sans push et test de fumée du compose sur la fixture (ajusté par D-57). |
| [D-57](docs/decisions/D-57.md) | Deux conteneurs `back` (API, 8091) et `front` (nginx, 8090) ; révise D-52. |
| [D-58](docs/decisions/D-58.md) | Serveur MCP : module `copilot-mcp` sans Spring, cas d'usage partagés dans `copilot-application`. |
| [D-59](docs/decisions/D-59.md) | Outils MCP : `search_items`, `list_alternate_recipes`, `plan_production`. |
| [D-60](docs/decisions/D-60.md) | MAXIMISE et `resourceLimits` d'abord dans le MCP seul (étendu par D-70 à D-79). |
| [D-61](docs/decisions/D-61.md) | Transport MCP stdio seulement, logs sur stderr ; HTTP en piste v2 avec le déploiement serveur. |
| [D-62](docs/decisions/D-62.md) | SDK MCP Java officiel (Jackson 3), repli JSON-RPC écrit à la main. |
| [D-63](docs/decisions/D-63.md) | Réponses MCP : JSON compact, statuts OPTIMAL / PARTIAL / UNBOUNDED, `isError`. |
| [D-64](docs/decisions/D-64.md) | Contenu de `copilot-application` : `CatalogSource`, `PlanningUseCase`, validation, `CatalogQueries`. |
| [D-65](docs/decisions/D-65.md) | Livraison MCP : jar shade, `.mcp.json` commité, tests stdio de bout en bout, pas d'image Docker. |
| [D-66](docs/decisions/D-66.md) | Polices et icônes embarquées dans le build, sans Google Fonts. |
| [D-67](docs/decisions/D-67.md) | nginx : fichiers hachés d'Angular en `public, max-age=31536000, immutable` (pas sur un 404), le reste en `no-cache`. |
| [D-68](docs/decisions/D-68.md) | Accessibilité pendant un calcul : opacité 0,75 et région `role="status"`. |
| [D-69](docs/decisions/D-69.md) | Liste des chips d'alternatives repliée sur les 6 premières. Révisée par D-109. |
| [D-70](docs/decisions/D-70.md) | MAXIMISE et `resourceLimits` dans le REST puis le front (deux PR). |
| [D-71](docs/decisions/D-71.md) | `PlanRequestDto` : `mode` et `resourceLimits`, facultatifs. |
| [D-72](docs/decisions/D-72.md) | `PlanResponse` : `mode`, `scale` (λ) et `bottlenecks` toujours à la racine. |
| [D-73](docs/decisions/D-73.md) | `Unbounded` en MAXIMISE : 422 `/problems/unbounded-plan`, « Production illimitée ». |
| [D-74](docs/decisions/D-74.md) | `GET /api/resources` : sources libres plafonnables et maximum de la carte. |
| [D-75](docs/decisions/D-75.md) | Plafond saisi borné à 1e6 /min (REST et MCP). |
| [D-76](docs/decisions/D-76.md) | Front : bascule « Débit fixe » / « Maximiser » en tête du panneau Objectif (révisé par D-80, D-81). |
| [D-77](docs/decisions/D-77.md) | Front : section repliable « Mes ressources » pour les plafonds. |
| [D-78](docs/decisions/D-78.md) | Front : carte de tête en Maximiser (révisé par D-80). |
| [D-79](docs/decisions/D-79.md) | Front : variante `unbounded` de `Problem`, bouton « Passer en débit fixe ». |
| [D-80](docs/decisions/D-80.md) | Front : en Maximiser, objectif masqué (proportion 1), carte « Débit maximal » ; révise D-76 et D-78. |
| [D-81](docs/decisions/D-81.md) | Front : changer de mode soumet le formulaire si un plan a déjà été demandé. |
| [D-82](docs/decisions/D-82.md) | Front : `formatQuantity` garde deux chiffres significatifs sous 0,01. |
| [D-83](docs/decisions/D-83.md) | Front : chaque plafond décrit par `aria-describedby` (consigne et maximum de la carte). |
| [D-84](docs/decisions/D-84.md) | Front : composant `resource-limits` extrait du panneau Objectif. |
| [D-85](docs/decisions/D-85.md) | Front : catalogue déplacé de `PlannerState` vers `CatalogState`. |
| [D-86](docs/decisions/D-86.md) | Front : `PlannerState.scale` retiré. |
| [D-87](docs/decisions/D-87.md) | Graphe : liens sur le tracé de dagre, libellés en nœuds Foblex. |
| [D-88](docs/decisions/D-88.md) | Graphe : réajustement 150 ms après un changement de taille de la zone. |
| [D-89](docs/decisions/D-89.md) | Front : `scrollbar-gutter: stable` pour ne pas réajuster le graphe. |
| [D-90](docs/decisions/D-90.md) | Graphe : largeur des libellés de lien mesurée au canvas. |
| [D-91](docs/decisions/D-91.md) | Graphe : bouton bascule « Mini-carte » et touche `m` (révisé par D-93). |
| [D-92](docs/decisions/D-92.md) | Front : vue du plan dans un bloc `@defer` préchargé au repos. |
| [D-93](docs/decisions/D-93.md) | Graphe : bouton « Mini-carte » toujours présent, inactif mais focalisable quand elle n'est pas proposée. |
| [D-94](docs/decisions/D-94.md) | Recherches du MAM cochées une à une, sans déduction des prérequis. |
| [D-95](docs/decisions/D-95.md) | Recherches du MAM proposées : celles qui débloquent une recette de production. |
| [D-96](docs/decisions/D-96.md) | Arbre d'une recherche du MAM déduit du nom de classe, noms français et anglais écrits à la main. |
| [D-97](docs/decisions/D-97.md) | Une recherche du MAM cochée rend utilisables ses recettes, alternatives comprises. |
| [D-98](docs/decisions/D-98.md) | Recherches du MAM livrées en deux PR : back, puis front. |
| [D-99](docs/decisions/D-99.md) | Front : section repliable « Recherches du MAM », cases groupées par arbre. |
| [D-100](docs/decisions/D-100.md) | Front : alternatives accordées par une recherche cochée, dans un groupe de chips à part, surlignées. |
| [D-101](docs/decisions/D-101.md) | Front : une case par recherche du MAM, avec les recettes qu'elle débloque. |
| [D-102](docs/decisions/D-102.md) | Front : arbres du MAM repliables, repliés au départ, avec le nombre de cases cochées. |
| [D-103](docs/decisions/D-103.md) | Front : « Réessayer » de la vue du plan garde le formulaire (`sessionStorage`) et ne dit plus « Plan calculé ». Révisée par D-108. |
| [D-104](docs/decisions/D-104.md) | Graphe : police des libellés attendue (1 s au plus) avant la première mise en page, graphe jamais recréé. |
| [D-105](docs/decisions/D-105.md) | Front : item de l'objectif choisi par son id, nom ambigu refusé. Révisée par D-110. |
| [D-106](docs/decisions/D-106.md) | Front : erreurs de champ du serveur levées à chaque soumission. Révisée par D-108. |
| [D-107](docs/decisions/D-107.md) | REST : schémas de requête OpenAPI détectés depuis les `requestBody`. |
| [D-108](docs/decisions/D-108.md) | Front : mode choisi pendant le chargement gardé, erreur du serveur gardée sans envoi, instantané illisible signalé. |
| [D-109](docs/decisions/D-109.md) | Front : fenêtre du repli des chips comptée sur les seules alternatives proposées. |
| [D-110](docs/decisions/D-110.md) | Front : items de même nom suffixés de leur forme. |
| [D-111](docs/decisions/D-111.md) | MCP : erreur inattendue au démarrage expliquée en français, erreurs graves d'un outil traduites, recherche repliée et comptée en lettres ou chiffres. |
| [D-112](docs/decisions/D-112.md) | Diagnostic : les recherches du MAM qui débloqueraient une cible inatteignable sont nommées. |
| [D-113](docs/decisions/D-113.md) | Fichiers de langue et de structure trouvés sans tenir compte de la casse, dossier vide signalé ; refus d'un plafond qui nomme l'item. |
| [D-114](docs/decisions/D-114.md) | Sauvegarde lue dans le navigateur ; seul un relevé d'usine neutre part au back, qui calcule le tableau ; révise D-06. |
| [D-115](docs/decisions/D-115.md) | Tableau v1 : bilan par item, machines arrêtées ou sous-utilisées, électricité ; écart à un objectif hors v1. Révisée par D-123 (cause) et D-124 (production électrique). |
| [D-116](docs/decisions/D-116.md) | Débit nominal (recette × horloge) et réel (× productivité mesurée) ; machine non mesurée comptée à part. |
| [D-117](docs/decisions/D-117.md) | Extracteurs sans table des nœuds en v1 : ressource lue, pureté inconnue ; ressource brute en consommation seule, production « inconnue ». |
| [D-118](docs/decisions/D-118.md) | Machines regroupées par recette en v1, position gardée ; zones déduites des positions en v2. |
| [D-119](docs/decisions/D-119.md) | Un seul instantané en v1 ; comparaison de deux relevés (écart des bilans par item) en v2. |
| [D-120](docs/decisions/D-120.md) | Écran « Mon usine » (`/usine`, lazy), lecture dans un Web Worker créé au premier dépôt, relevé dans `SaveState` en mémoire seule (révisée). |
| [D-121](docs/decisions/D-121.md) | v1 : spike, PR back (relevé, calcul, progression), PR front (écran et import de la progression) ; inconnus ignorés et comptés. |
| [D-122](docs/decisions/D-122.md) | Progression exacte : `schematicIds` remplace `tier` et le MAM ; alternatives possédées ajoutées aux cases, toujours décochables. |
| [D-123](docs/decisions/D-123.md) | Cause d'un arrêt par élimination sur les inventaires : « En manque d'entrée » ou « Sortie bloquée » ; révise D-115. |
| [D-124](docs/decisions/D-124.md) | Production électrique des générateurs (capacité × productivité) et écart à la consommation ; carburant des générateurs hors v1. |
| [D-125](docs/decisions/D-125.md) | Rapport d'usine avec les noms des machines et des recettes ; corps borné à 16 Mo, nginx à 17 Mo. |
| [D-126](docs/decisions/D-126.md) | Assistant de « Mon usine » : chat de diagnostic en lecture seule par l'API Claude, premier panneau de l'accordéon, vide au départ ; aucune section ouverte à l'arrivée d'un rapport. |
| [D-127](docs/decisions/D-127.md) | Client de l'API Claude écrit à la main (JDK, Jackson 3) derrière un port de `copilot-application`, module `copilot-claude` ; SDK officiel écarté (Jackson 2). |
| [D-128](docs/decisions/D-128.md) | Contexte de l'assistant : rapport condensé dans le prompt (bilan, groupes, électricité), outil `factory_machines` pour le détail ; le front renvoie le rapport à chaque question. |
| [D-129](docs/decisions/D-129.md) | Catalogue d'outils neutre dans `copilot-application` (`application.tools`), traduit sans réécriture par `copilot-mcp` et `copilot-claude` ; variantes et outils de l'assistant produits dans `copilot-application` (précisée). |
| [D-130](docs/decisions/D-130.md) | Les plans de l'assistant reçoivent toujours la progression du rapport (`schematicIds` et alternatives possédées), retirées du schéma vu par le modèle ; « et si » hors v1 (précisée). |
| [D-131](docs/decisions/D-131.md) | Clé de l'API dans `ANTHROPIC_API_KEY` (`.env` ignoré, variable en dev), jamais loggée ni renvoyée ; hook `pre-commit` et push protection GitHub avant le push, gitleaks en CI en filet, aucun secret dans Actions (révisée). |
| [D-132](docs/decisions/D-132.md) | Modèle de l'assistant : Sonnet 5.5 à effort `medium` par défaut (`.env`), modèle et effort changeables dans le chat parmi une liste autorisée ; modèle et tokens sous chaque réponse. |
| [D-133](docs/decisions/D-133.md) | Garde-fous de l'assistant : historique en texte seul, cache des outils et du condensé, 6 tours d'outils, 8 000 tokens, 20 échanges, 2 000 caractères. |
| [D-134](docs/decisions/D-134.md) | Erreurs de l'assistant en `Problem` français dans le fil (clé absente ou refusée, crédit épuisé, 429, surcharge, réseau, refus) ; aucun nouvel essai automatique ; statut par un `GET`. |
| [D-135](docs/decisions/D-135.md) | Réponse de l'assistant en flux SSE (lue par `fetch`, nginx sans tampon) avec ligne d'état des outils ; markdown par `marked`, assaini, sans HTML brut ni Mermaid. |
| [D-136](docs/decisions/D-136.md) | Conversation effacée à chaque nouvelle sauvegarde ; résumé de l'en-tête replié « Assistant » ; bouton « Arrêter » pendant la réponse. |
| [D-137](docs/decisions/D-137.md) | Assistant livré en trois PR : catalogue d'outils partagé, back (`copilot-claude`, SSE, sécurité), front (panneau, README, banc d'essai). |
| [D-138](docs/decisions/D-138.md) | Back de l'assistant : variante `plan_production` sans progression ni alternatives, limite de dépense à part, événements `text` / `tool` / `done` / `error`, `factory_machines` à 50, hook `pre-commit` versionné. |

Risques du premortem du solveur (R-01 à R-11) : voir [`docs/premortem-solveur.md`](docs/premortem-solveur.md).

## Points ouverts

Questions de conception à trancher et limites connues : [`docs/points-ouverts.md`](docs/points-ouverts.md).
