# CONTEXT — Satisfactory Copilot

Langage du domaine, index des décisions et points ouverts. Chaque décision porte un identifiant `D-xx`
qu'on retrouve dans le code. Le détail est dans `docs/`, à lire seulement quand on en a besoin :
- [`docs/decisions.md`](docs/decisions.md) : texte complet de D-01 à D-69 (et la révision de D-04) ;
- [`docs/premortem-solveur.md`](docs/premortem-solveur.md) : risques R-01 à R-11 et leurs mitigations ;
- [`docs/historique.md`](docs/historique.md) : points ouverts clos (graphe D-87 à D-93, T6, T8, étape 3) ;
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
| D-42 | Barre flottante en haut à droite du graphe : − / + / Ajuster et bascule horizontal / vertical (défaut horizontal, gardée pour la session, ajustement après bascule). |
| D-43 | Mini-carte en bas à droite, affichée quand l'ajustement à l'écran descend sous l'échelle 0,6 ; décidée à chaque ajustement, pas à chaque zoom. |
| D-44 | Nœud d'étape : « Machine ×exact », nom de la recette + badge « alt », débit de `outputs[0]` ; nœud de ressource brute comme la maquette. |
| D-45 | Molette seule = défilement de la page ; Ctrl + molette et pincement = zoom (0,2 à 2) ; glisser du fond ; clavier sur la zone (flèches, +, −, 0) ; le Tableau est l'équivalent accessible. |
| D-46 | Mise en page par une fonction pure maison `PlanResponse` + orientation → graphe positionné, avec `@dagrejs/dagre` et des tailles de nœud fixes ; `@foblex/flow-dagre-layout` écarté. |
| D-47 | Cadrage : graphe atténué inchangé pendant un calcul ; mise en page et ajustement à chaque nouveau plan et à chaque retour depuis le Tableau. |
| D-48 | Livraison : branche `feat/plan-graph`, dossier `planner/results/plan-graph/`, spike Foblex en tâche 1 avec repli ngx-vflow, légende mise à jour. |
| D-49 | Données du jeu montées en volume en lecture seule (`SATISFACTORY_DOCS_DIR`), jamais copiées dans l'image ; image autonome privée en piste v2. |
| D-50 | Image sur `eclipse-temurin:25-jre-alpine`, jar Spring Boot en couches ; jlink et image native écartés. |
| D-51 | Pas d'optimisation du démarrage (1,5–1,7 s mesurées) ; healthcheck Actuator avec `start_period`, `MaxRAMPercentage=50` et `mem_limit: 512m` (révisés après mesure sous charge). |
| D-52 | **Révisée par D-57.** Front assemblé dans le Dockerfile ; il est maintenant servi par le conteneur nginx `front`, et le fallback SPA de `copilot-app` est supprimé. |
| D-53 | Actuator : `health` seul, sans détails, sondes liveness/readiness, même port 8080. |
| D-54 | Image : CORS vide, `forward-headers-strategy=native` (proxy HTTPS) ; Swagger actif, coupable par variable. |
| D-55 | `compose.yaml` : port lié à `127.0.0.1` par défaut (`COPILOT_BIND`), volume `${SATISFACTORY_DOCS_DIR:?}` → `/data/docs:ro`, `.env.example`, `.dockerignore` strict, utilisateur non-root UID 10001. Ajusté par D-57 : services `back`/`front`, ports `COPILOT_FRONT_PORT`/`COPILOT_BACK_PORT`. |
| D-56 | CI `docker.yml` sans filtre de chemins : build (cache gha, sans push), test de fumée sur la fixture (healthy, front, SPA, API, non-root), taille affichée. Ajusté par D-57 : bake depuis le compose, fumée sur tout le compose. |
| D-57 | Deux conteneurs `back` (API, port 8091) et `front` (nginx : client, fallback SPA, relais `/api` et Swagger, port 8090), le front démarré une fois le back sain ; révise D-52. |
| D-58 | Serveur MCP : module `copilot-mcp` sans Spring, second adaptateur entrant ; cas d'usage extrait de `copilot-app` vers `copilot-application` (Java pur), partagé par REST et MCP. |
| D-59 | Outils MCP : `search_items`, `list_alternate_recipes`, `plan_production` (modes FIXED / MAXIMISE, `resourceLimits` saisis dans les deux modes, D-08b). |
| D-60 | MAXIMISE et `resourceLimits` dans le MCP seulement ; REST et front inchangés, à étendre dans une fonctionnalité dédiée (étendu au REST par D-70 à D-74, au front par D-76 à D-79). |
| D-61 | Transport MCP stdio seulement, logs sur stderr ; HTTP en piste v2 avec le déploiement serveur. |
| D-62 | SDK MCP Java officiel (Jackson 3), spike en tâche 1 (pas de Jackson 2 ni de Spring en transitif), repli JSON-RPC écrit à la main. |
| D-63 | Réponses MCP : JSON compact (`structuredContent` + texte), statuts OPTIMAL / PARTIAL / UNBOUNDED, `isError` pour requête invalide, inatteignable et anomalie. |
| D-64 | `copilot-application` : port `CatalogSource`, `DocsDirectoryCatalogSource`, `PlanningUseCase` (`PlanQuery` → `PlanResult` du solveur), validation, `StepOrder`, `CatalogQueries` ; mappers et Spring restent dans `copilot-app`. |
| D-65 | Livraison MCP : jar shade, `.mcp.json` commité (`${SATISFACTORY_DOCS_DIR}`), pas d'image Docker en v1, tests stdio de bout en bout dans `maven.yml`, branche `feat/mcp-server`. |
| D-66 | Polices et icônes embarquées (`@fontsource/roboto`, `@fontsource/roboto-mono`, `material-symbols`), plus de Google Fonts ; garde dans `web.yml`. |
| D-67 | nginx : fichiers hachés d'Angular en `public, max-age=31536000, immutable` (pas sur un 404), le reste en `no-cache`. |
| D-68 | Plan atténué à `opacity: 0.75` pendant un calcul (AA) ; région `role="status"` : « Calcul du plan… » puis « Plan calculé ». |
| D-69 | Chips des alternatives repliées sur les 6 premières (plus les cochées, et les décochées jusqu'au repli suivant), bouton « Voir les N autres » / « Réduire la liste ». |
| D-70 | MAXIMISE et `resourceLimits` dans le REST et le front (suite de D-60) : deux PR, le REST d'abord, puis le front. Le contrat REST est tranché en tenant compte des besoins du front. |
| D-71 | `PlanRequestDto` reçoit `mode` (`FIXED` par défaut ou `MAXIMISE`) et `resourceLimits` (`[{itemId, ratePerMinute}]`, 0 = absente), facultatifs et valables dans les deux modes. Ce sont les noms du MCP et de `PlanQuery`, qui gardent ainsi les chemins d'erreur. En MAXIMISE, `targets[].ratePerMinute` reste le nom du champ et porte une proportion. |
| D-72 | `PlanResponse` reçoit `mode`, `scale` (λ) et `bottlenecks` à sa racine, toujours présents : `scale` = 1 et `bottlenecks` vide en FIXED atteint. Les goulots reprennent le `BottleneckDto` du 422 ; le `partialPlan` du 422 les porte aussi. |
| D-73 | `Unbounded` (MAXIMISE) répond 422 `/problems/unbounded-plan`, « Production illimitée », avec `unboundedTargets` (items) et un `detail` partagé avec le MCP (`UnboundedExplanation`) qui conseille le mode FIXED : toute source libre ayant un plafond fini, seul un objectif qui n'en consomme aucune (eau, énergie quantique) est non borné, et un plafond n'y changerait rien (second avis Opus). Un 200 porte toujours un plan. En FIXED, `Unbounded` reste une anomalie qui répond 500 (D-22). |
| D-74 | `GET /api/resources` : les sources libres plafonnables, dans l'ordre du catalogue, `[{item, mapMaximumPerMinute}]`, tirées de `CatalogSource.mapMaxima()`. `/api/items` reste inchangé. |
| D-75 | Plafond saisi borné à 1e6 /min (au lieu de 1e9), pour le REST comme pour le MCP : près de 1e9, le bruit du solveur fait échouer sa vérification sur des plans valides (500). 1e6 reste dix fois au-dessus du plus grand maximum de la carte. Revue Dylan Dog de D-71, `RealGameLimitsTest`. |
| D-76 | Front (PR 2 de D-70) : le mode se choisit avec un `mat-button-toggle-group` « Débit fixe » / « Maximiser », placé en tête du panneau Objectif. En Maximiser, les débits deviennent des « Proportion », sans « /min ». Changer de mode garde les nombres saisis. Révisé par D-80 et D-81. |
| D-77 | Front : les plafonds se saisissent dans une section repliable « Mes ressources » (`mat-expansion-panel`), repliée par défaut, dans les deux modes. Elle a une ligne par source de `GET /api/resources`. Un champ vide vaut le maximum de la carte, affiché en grisé ; 0 = absente ; borne [0, 1e6]. Seuls les champs remplis partent dans `resourceLimits`. L'en-tête compte les plafonds saisis. |
| D-78 | Front : en Maximiser, une carte en tête de `summary-cards` affiche « × λ » (deux décimales) et les goulots (« plafond atteint » pour `CAP`, « surplus interdit » pour `FORBIDDEN_SURPLUS`). En Débit fixe, aucune carte ; le plan partiel garde `plan-problem`. Révisé par D-80 : la carte montre le débit maximal. |
| D-79 | Front : le 422 `unbounded-plan` devient une variante `unbounded` du type `Problem`, affichée par `plan-problem` : titre « Production illimitée », `detail` du serveur, `unboundedTargets` nommés, et un bouton « Passer en débit fixe » qui bascule le mode et relance le calcul avec les mêmes nombres (révisé par D-81 : depuis le formulaire). |
| D-80 | Front : en Maximiser, le champ de l'objectif est masqué et la proportion envoyée vaut 1. Avec un seul objectif, le plan n'en dépend pas, et λ est alors le débit maximal. Le débit saisi en Débit fixe est gardé. La carte de tête devient « Débit maximal » (débit obtenu et item, puis les goulots) et λ n'est plus affiché. Le champ reviendra avec les objectifs multiples (v2). Révise D-76 et D-78. |
| D-81 | Front : changer de mode, par la bascule ou par « Passer en débit fixe », soumet le formulaire actuel si un plan a déjà été demandé. S'il est invalide, le mode change sans calcul et les erreurs s'affichent. Une valeur modifiée sans cliquer sur Calculer n'est plus ignorée. `PlannerState.setMode` disparaît : `ObjectivePanel.changeMode` le remplace. Quand « Passer en débit fixe » ne peut pas calculer, le bandeau reste et le focus va au premier champ en erreur (revue Dylan Dog). |
| D-82 | Front : `formatQuantity` garde deux chiffres significatifs sous 0,01 (0,0034 au lieu de 0). Elle sert au titre du plan et à la carte du débit maximal. |
| D-83 | Front : chaque plafond de « Mes ressources » est décrit, par `aria-describedby`, par la consigne de la section et par un texte masqué « Maximum de la carte : 12 600 m³/min ». Le `placeholder` reste. |
| D-84 | Front : « Mes ressources » est extraite dans le composant `resource-limits`, qui reçoit le `FieldTree` des plafonds, les ressources et l'état replié (`model`). Les validations et l'ouverture sur erreur restent dans le formulaire unique du panneau Objectif. |
| D-85 | Front : le catalogue (items, recettes alternatives, ressources plafonnables, comptes, chargement, échec, relecture) passe de `PlannerState` à `CatalogState` dans `shared/catalog/`. La barre du haut n'importe plus `planner/`, et l'état du planificateur ne part plus dans le bundle initial (D-31). `PlannerState` ne garde que le mode, la requête et le plan. |
| D-86 | Front : `PlannerState.scale`, sans lecteur depuis D-80, est retiré ; `plan-problem` lit le λ du plan partiel dans le problème lui-même. |
| D-87 | Graphe : chaque lien suit le tracé de dagre (`f-connection-waypoints` invisibles, lien `segment`), avec des coudes calculés au milieu de l'espace libre entre deux rangs, pour ne jamais longer une colonne de libellés ; son libellé est un nœud Foblex sans connecteur posé à la place que dagre lui réserve, masqué dans la mini-carte. La boîte du graphe englobe nœuds, libellés et points de passage. Le libellé dans le lien (`fConnectionContent`) est écarté : Foblex le repousse près d'un bout. Spec : [`docs/spec-web-graph-links.md`](docs/spec-web-graph-links.md). |
| D-88 | Graphe : un `ResizeObserver` sur la zone réajuste le plan 150 ms après le dernier changement de taille, sauf au premier signal ; toujours, même après un zoom de l'utilisateur. |
| D-89 | Front : `scrollbar-gutter: stable` sur `html` réserve toujours la place de la barre de défilement, pour que son apparition ne réajuste pas le graphe (D-88) ni n'efface le zoom. Garde dans `web.yml` sur le CSS du build (les tests ne chargent pas les styles globaux). Écarté : ignorer les variations de largeur sous un seuil (largeur de barre variable, petit redimensionnement ignoré). |
| D-90 | Graphe : la place d'un libellé de lien est sa largeur mesurée (`measureText` d'un canvas, police lue sur le style calculé d'une sonde `.edge-label`, plus l'espacement des lettres), arrondie au pixel supérieur, plus 12 px. Estimation de 7 px par caractère en repli (sans canvas). Si la police n'est pas chargée, `document.fonts.load` puis nouvelle mesure et graphe recréé une fois. Écartés : mesurer les libellés rendus puis refaire la mise en page (deux passes), table de largeurs en dur. |
| D-91 | Graphe : bouton bascule « Mini-carte » (icône `map`, libellé et infobulle fixes, `aria-pressed` et fond marqué quand elle est affichée, `aria-keyshortcuts`) dans la barre, présent quand la mini-carte est proposée (D-43) (révisé par D-93), et touche `m` sur la zone (répétition ignorée). Choix gardé par `PlanView` comme l'orientation (session de l'écran), sans réajustement. Écartés : réserver sa place dans l'ajustement (marge symétrique de Foblex), transparence au survol, mini-carte hors de la zone. |
| D-92 | Front : la vue du plan (`app-plan-view` : graphe Foblex et dagre, Tableau) est un bloc `@defer (when plan; prefetch on idle)` de `planner-page`, posé hors du `@if (plan)` pour précharger son chunk dès que la page est au repos ; `@loading` (barre « Chargement de la vue du plan… ») et `@error` (bandeau, « Réessayer » recharge la page). Chunk du formulaire de 835 à 325 ko bruts (158 → 52 ko transférés), vue à part (518 ko, 110 ko transférés) ; bundle initial + 17 ko bruts (+ 2 ko transférés, moteur `@defer`). Garde dans `web.yml` : Foblex seul dans son chunk. Écartés : reporter le seul graphe (Tableau de 41 ko, deux blocs), route lazy à part. |
| D-93 | Graphe : le bouton « Mini-carte » est toujours dans la barre ; quand elle n'est pas proposée (D-43), il est inactif mais focalisable (`disabledInteractive` de Material, `aria-disabled`), avec l'infobulle « Mini-carte proposée quand le plan ne tient pas à l'écran », qui décrit la règle et non la vue (elle reste vraie après un zoom, que D-43 ne réévalue pas ; revue Opus), et ignore clic et `m`. `aria-pressed` et le fond gardent le choix de l'utilisateur (« affichée »), même inactif, l'icône prenant la couleur « inactif » de Material. `aria-keyshortcuts` retiré : la touche `m` agit sur la zone, jamais quand le bouton a le focus (revue Dylan Dog). Écartés : masquer le bouton (focus perdu, choix sans indice), `disabled` natif (focus perdu). |

Risques du premortem du solveur (R-01 à R-11) : voir [`docs/premortem-solveur.md`](docs/premortem-solveur.md).

## Points ouverts
- **Horloge des machines à puissance variable (T4)** : le wiki ne dit pas comment l'horloge agit sur l'intervalle [min, max] du Converter, du Particle Accelerator et du Quantum Encoder. Hypothèse retenue : la loi (x / 100)^1,321928 s'applique aux deux bornes. À vérifier en jeu.
- **Cibles d'ordres de grandeur très différents (revue finale)** : au-delà d'un rapport d'environ 10¹⁰ entre la plus grande et la plus petite cible, le solveur traite les petits coefficients comme nuls. Le LP de λ peut alors surestimer λ (repli par paliers, λ annoncé possiblement sous-estimé) ou rompre (Infeasible λ = 0 sans goulot). {AluminaSolution 10⁷, PackagedNitrogenGas 10⁻³}, [MACHINES, POWER], où un niveau suivant devenait infaisable malgré le figement (T2, R-03), aboutit désormais dans les 24 configurations : reprise sans presolve (T6), puis palier suivant de l'échelle de λ (T7, λ sous-estimé de 1 % dans le pire cas).
- **Poussière résiduelle (T5, résidu accepté)** : sur 644 plans (182 items × 7 ordres de critères), 2 gardent des recettes juste sous le seuil de 10⁻⁴ au ε par défaut (Space Elevator Part 4, ≈ 9e-5 × la plus grande) et 1 à ε = 1 % (Silica).

- **Recherches du MAM inaccessibles par l'API (revue Opus de `copilot-app`, 2026-11-27 ; **reporté en v2**)** : `Progression.upToTier` exclut le MAM et la requête n'a aucun champ pour l'ajouter. Sur les vraies données, 20 items listés par `GET /api/items` (carburant ionisé, tissu, éclat de puissance, munitions, filtres…) répondent donc toujours 422 `UNREACHABLE`, même avec toutes les alternatives. Pistes v2 : un champ de la requête pour les recherches du MAM, ou les inclure au preset de palier.

- **Vue Graphe (`copilot-web`, 2026-11-28 ; limites acceptées en v1)** :
  - **Vue du plan pas encore chargée** (D-92) : si le premier calcul revient avant la fin du préchargement (réseau très lent), la barre « Chargement de la vue du plan… » s'affiche sous les cartes. Un chunk introuvable (client périmé après un déploiement, réseau coupé pendant le préchargement) affiche le bandeau d'erreur au premier plan, même si le réseau est revenu : l'échec d'un `@defer` est définitif, seul le rechargement (qui remet le formulaire à zéro) récupère, et « Plan calculé » est annoncé quand même (D-68). La garde de `web.yml` ne suit que Foblex : un import direct de dagre dans le formulaire passerait.
  - **Police des libellés chargée après le premier rendu** (D-90) : à la toute première visite, le graphe est recréé et réajusté une fois la police arrivée, ce qui efface un zoom fait entre-temps.
  - **Mesure figée pour la vie du graphe** (D-90, revue Dylan Dog) : elle n'est refaite qu'au chargement de la police ; un changement de police CSS en cours de session ne remesure pas. Une police que le canvas refuserait (`context.font` ignoré en silence) serait mesurée avec la police par défaut du canvas ; inatteignable avec un style calculé. Un chargement qui échoue pendant un changement de plan n'est redemandé qu'au changement suivant.
  - **Item retrouvé par son nom affiché** : aucun doublon de nom (accents et casse ignorés) dans les vraies données ; s'il en apparaît, passer l'id en valeur d'option avec `displayWith`.
  - **Erreur de champ du serveur** : elle bloque le renvoi de la même valeur tant que le champ n'est pas modifié ; inatteignable aujourd'hui, les bornes du front étant celles du serveur.
  - **`OpenApiConfig.REQUEST_SCHEMAS`** : liste à tenir à jour ; un nouveau corps de requête qui n'y serait pas aurait tous ses champs déclarés obligatoires.

- **Finitions du client (`feat/web-polish`, D-66 à D-69, revue Dylan Dog du 2026-11-28 ; limites acceptées)** :
  - **Police d'icônes de 4 Mo** (D-66) : `material-symbols` est une police variable complète, téléchargée une fois puis gardée un an (D-67). Au premier chargement sur un réseau lent, les icônes restent invisibles jusqu'à 3 s (`font-display: block`). Piste : un sous-ensemble des icônes utilisées, ou des SVG.
  - **Chip poussée hors du repli par un ajout** (D-69) : une alternative ajoutée par le champ prend sa place dans l'ordre de D-34 ; si elle tombe parmi les 6 premières, l'ancienne 6ᵉ chip non cochée passe sous le repli.
  - **404 d'un nom haché sans `Cache-Control`** (D-67) : voulu pour ne pas cacher un 404 un an, mais un CDN ou un reverse proxy devant le front applique alors son propre défaut.
  - **Règle des fichiers hachés large** (D-67) : tout fichier `nom-XXXXXXXX.ext` (8 lettres ou chiffres, casse mélangée pour les chunks lazy depuis D-92) est servi `immutable`, haché ou non ; `public/` ne contient que `favicon.ico`.

- **Conteneurisation (`feat/docker`, 2026-11-28 ; limites acceptées en v1, pistes v2)** :
  - **`X-Forwarded-*` toujours cru** : l'image fixe `server.forward-headers-strategy=native` (D-54), et Tomcat croit ces en-têtes venant d'une adresse interne (10/8, 172.16/12, 192.168/16, 127/8). Avec Docker Desktop, Docker rootless ou un client IPv6 relayé par `docker-proxy`, tout client arrive d'une adresse interne : ses `X-Forwarded-*` sont donc toujours crus (revue Opus). Seule la décision CORS en dépend, sans authentification ; un navigateur d'une autre origine ne peut poser ces en-têtes qu'après un preflight, que la liste vide refuse.
  - **Images de 373 Mo (back) et 103 Mo (front)** décompressées (D-50, D-57, D-66 : 10 Mo de polices), dont 315 Mo de base JRE pour le back. Piste : un JRE jlink, si la taille gêne.
  - **amd64 seulement** en CI. Un serveur ARM demanderait `platforms: linux/amd64,linux/arm64` (QEMU, build plus long).
  - **Dossier de l'hôte créé par Docker Desktop** : la syntaxe longue du compose (`create_host_path: false`) fait échouer le lancement sur un chemin absent avec le moteur Linux, mais Docker Desktop sous Windows crée quand même un dossier vide ; l'application échoue alors sur « en-US.json introuvable ».
  - **`JAVA_TOOL_OPTIONS`** porte seul `-XX:MaxRAMPercentage=50` : le redéfinir sans le reprendre ramène le tas à 25 % de `mem_limit` (128 Mo pour 512 Mo, sous les 144 Mo mesurés suffisants), non mesuré.
  - **SELinux** (Fedora, RHEL) : sans `selinux: z` sur le montage, l'accès est refusé et le message de démarrage (« n'existe pas » ou « pas lisible … chmod ») oriente vers un mauvais remède ; seul `.env.example` le signale.
  - **Compression HTTP** : par le front, nginx compresse en gzip le client et le JSON de l'API de plus de 1 Ko (D-57) ; en direct sur le port du back, l'API part non compressée.
  - **Healthcheck** : `/actuator/health` agrège aussi l'espace disque ; un disque plein rend le conteneur `unhealthy` (sans redémarrage, `restart` ne regarde pas la santé).
  - **CI** : les caches `RUN --mount=type=cache` (`~/.m2`, `~/.npm`) ne sont pas exportés par `cache-to: type=gha` ; un changement d'un module Java retélécharge les dépendances Maven. Images de base épinglées par étiquette, pas par condensat.
  - **Relais nginx** (D-57) : `/API/items` (autre casse) n'est pas relayé et tombe sur le client, qui redirige vers l'accueil ; le relais passe par le DNS de Docker (`resolver 127.0.0.11`, cache de 10 s), donc un back recréé peut répondre 502 pendant quelques secondes. Sans back, le front reste sain et `/api` répond 502 : le client affiche « Le serveur ne répond pas ».
  - **Reverse proxy devant le front** (revue Dylan Dog de D-57) : il doit transmettre `Host` ou `X-Forwarded-Host`. Un proxy qui réécrit `Host` vers `127.0.0.1:8090` sans `X-Forwarded-Host` fait refuser tout POST (403). Un hôte réécrit par un attaquant, comme pour le rebinding DNS, passe le contrôle de même origine, qui repose sur `Host` : impact limité par la liaison à 127.0.0.1 et l'absence d'écriture.
  - **Routes d'Angular** : un dernier segment contenant un point (`/plans/v1.2`) répond 404 (règle des fichiers de `nginx.conf`), de même qu'un segment de la forme `nom-XXXXXXXX.ext` (8 lettres ou chiffres, règle des fichiers hachés de D-67) ; un dossier du build demandé avec `/` final répond 403, ce qui vaut désormais pour `/media/` (polices, D-66). Aucune route concernée aujourd'hui (routes `''` et `**`).
  - **Ordre de démarrage** : `depends_on: service_healthy` ne joue qu'au démarrage du projet (Docker Desktop, `docker compose up` ou `start`) ; démarrer le front seul dans Docker Desktop ne relance pas le back.
  - **Pistes v2** : image autonome contenant les données, poussée sur un registre privé seulement (D-49) ; publication sur GHCR ; scan de vulnérabilités (Trivy) ; endpoints `info` / `metrics` à protéger (D-53) ; HTTPS, reverse proxy et authentification sur le serveur.

- **Front MAXIMISE, suite (D-80 à D-84, revue Dylan Dog du 2026-11-28 ; limites acceptées)** :
  - **Une erreur serveur sur un plafond bloque le changement de mode** : tant que le plafond refusé n'est pas modifié, la bascule change le mode sans calculer (D-81) ; la section se déplie et l'erreur reste visible.
  - **Bandeau « Production illimitée » maintenu** quand « Passer en débit fixe » ne peut pas calculer : son texte reste juste (le plan n'a pas été recalculé), le focus va au champ en erreur.
- **REST MAXIMISE (`feat/rest-maximise`, revues Dylan Dog et Opus du 2026-11-28 ; limites acceptées)** :
  - **Marge de D-75 vérifiée sur 8 cas seulement** (`RealGameLimitsTest`, ceux qui rompaient à 1e9) : le balayage des 182 items du solveur ne tourne qu'aux maxima de la carte. Piste : le relancer une fois avec toutes les sources à 1e6.
  - **Test de fumée Docker** : `docker.yml` n'appelle ni `GET /api/resources` ni une requête MAXIMISE ; le relais nginx de `/api/` est générique.

- **Serveur MCP (`feat/mcp-server`, revue Dylan Dog du 2026-11-28 ; limites acceptées en v1)** :
  - **Exception inattendue au démarrage** : `McpMain` ne traduit que `CatalogUnavailableException`. Une `UncheckedIOException` du chargeur ou de `MapMaxima.load()` sort en trace anglaise sur stderr (code 1, stdout vide).
  - **stdin fermé juste après les requêtes** (usage scripté) : le serveur s'arrête à la fin de stdin et peut perdre des réponses encore en cours. Un vrai client MCP garde stdin ouvert.
  - **Langue sensible à la casse** : `COPILOT_GAME_DATA_LOCALE=en-us` cherche `en-us.json`, absent sur un système de fichiers sensible à la casse. Le message d'erreur reste juste.
  - **Recherche** :
    - les lettres sans décomposition Unicode (ß, ł, ø, œ) ne sont pas repliées ;
    - la longueur minimale compte des unités UTF-16 (un emoji passe pour 2 caractères) ;
    - une recherche faite seulement de séparateurs (« -- ») répond une liste vide.
  - **Message de l'eau** : toute ressource brute qui n'est pas une source libre reçoit le message de l'eau, ce qui n'est juste qu'avec les données actuelles (D-09).
  - **MAXIMISE aux extrêmes** :
    - des proportions sur 15 ordres de grandeur donnent « Plan impossible » sans cause ;
    - un plafond proche de 1e9 sur une ressource multipliée par les recettes pouvait donner `UNBOUNDED`, avec le conseil d'ajouter un plafond qui existe déjà ; les plafonds sont désormais bornés à 1e6 (D-75), mais le cas n'est pas réexaminé. Il vaut aussi pour le 422 `unbounded-plan` du REST (D-73).
  - **Plafonds partiels** : une ressource sans plafond saisi garde le maximum de toute la carte. Au palier 9, le Converter transforme d'autres minerais en minerai de fer, si bien que « 480 de fer et 240 de cuivre » donne 262 ordinateurs/min, limités par le pétrole brut. C'est conforme au jeu, mais surprenant ; la description de l'outil le dit.
  - **Erreurs graves de la JVM** : `CopilotTools.guarded` n'attrape que les `RuntimeException` ; une `StackOverflowError` ou une `OutOfMemoryError` sortirait du gestionnaire de l'outil.

Questions de conception à trancher (relevées en revue, 2026-11-22 ; **reportées en v2**, décision du 2026-11-22 : la v1 est un MVP) :
- **λ cédé pour un critère secondaire (T7)** : dans l'échelle de λ, λ est de fait le premier critère ; une rupture d'un niveau suivant fait descendre d'un palier (E-01), soit 1 % de λ perdu sur le cas connu et jusqu'à 90 % au palier 0,1, sans signal dans le résultat. Alternative : rendre, au même λ, le plan déjà optimal pour les niveaux 0..k−1 et évaluer les suivants sans les résoudre ; elle couvrirait aussi le mode fixe à λ = 1 (E-02), qui lève encore une exception.
- **Plancher de précision du figement (T6)** : ε minimal (1e-6) est de l'ordre de l'arrondi du presolve d'ojAlgo. Si d'autres ruptures apparaissent, relever ε minimal (1e-5) ou donner à la marge un plancher égal à la tolérance du solveur, plutôt qu'ajouter des reprises.

Limites connues (risques résiduels, sans correction ; **reportées en v2**) :
- **Reprise sans presolve (T6)** : seul un état non optimal la déclenche ; un résultat « optimal » mais au-delà du figement passerait inaperçu (le vérificateur ne contrôle pas les figements). Un échec du premier niveau dû au presolve serait rapporté comme une infaisabilité, sans reprise. Le test unitaire dépend du presolve d'ojAlgo 58 : aucun test sentinelle ne signale une reprise devenue inutile après une mise à jour.
- **Échelle de λ (T7)** : une rupture au premier niveau d'un palier sort toujours de l'échelle ; le message levé ne dit pas quel palier a rompu ; le mutant « rupture aussi au premier niveau » n'est pas testable sans rupture numérique construite.
- **Nettoyage de la poussière (T5)** : le rejeu peut être infaisable (retirer la poussière demande une recette hors support) ou tomber dans le piège du presolve ; la poussière reste alors sans signal. Un plan nettoyé n'est pas réexaminé pour une nouvelle poussière. La restriction au support n'est tuée que par un test sur données réelles.
- **Filtre par coûts réduits (T2)** : à côté d'une très grosse recette, il peut exclure un vrai compromis (marge / coût réduit sous 10⁻³ × le plus grand nombre de machines), surtout à ε élevé.
