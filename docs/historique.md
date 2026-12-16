# Historique — points ouverts clos

Points ouverts de [`points-ouverts.md`](points-ouverts.md) (autrefois dans `CONTEXT.md`) une fois tranchés ou corrigés, du plus récent au plus ancien.

Points clos par `feat/ojalgo-58-1` (montée en ojAlgo 58.1.0, 2026-12-16) :
- Faux UNBOUNDED d'ojAlgo 58 (T8, U-01), cas de T8 : corrigé dans 58.1.0 (commit `3413173`, issue #58) sur le tableau dense, le simplexe qu'ojAlgo choisit pour nos modèles ; un défaut résiduel sur le simplexe révisé reste ouvert dans [points-ouverts/solveur.md](points-ouverts/solveur.md). Cause établie par le mainteneur : les cycles de recettes à effet net nul (emballer puis déballer, alternatives qui se compensent) sont des directions non bornées à coût réduit nul ; les coûts réduits, mis à jour par incréments entre deux refactorisations de la base, avaient dérivé à −3,3 × 10⁻⁷ et le cycle passait pour améliorant. La borne λ ≤ 1 n'était pas la cause, ni le rapport des cibles (cause probable notée par T8, infirmée). Le LP de λ borné du cas de T8 sort OPTIMAL ; la sentinelle qui attendait UNBOUNDED est retirée, le test reste une non-régression et la reprise sans la borne est gardée (conseil du mainteneur).
- Petits modèles en tableau dense : `model.options.sparse = Boolean.TRUE` n'est pas activé. Sur 8 000 demandes aléatoires réelles en 58.1.0, il donne les mêmes résultats et le même nombre de reprises sans presolve, mais fait apparaître un faux UNBOUNDED du LP de λ borné (aucun sans l'option) : c'est le simplexe révisé qui garde le défaut.

Point clos sans correction par `docs/close-t4-clock` (2026-11-29) :
- Horloge des machines à puissance variable (T4) : l'hypothèse devient la règle, la loi (x / 100)^1,321928 s'applique aux deux bornes [min, max] du Converter, du Particle Accelerator et du Quantum Encoder. Le wiki la donne pour toute machine de production, sans règle à part pour celles-ci ([Clock speed](https://satisfactory.wiki.gg/wiki/Clock_speed)) ; la vérifier en jeu demande la fin de partie. Une erreur ne toucherait que l'intervalle de puissance affiché avec l'horloge (`PlanPower`), pas le choix des recettes : le critère `POWER` compte la puissance à 100 %. À rouvrir si une mesure en jeu dit autre chose.

Point clos par `feat/mam-tree-english` (D-96 révisée, 2026-11-29) :
- Noms des arbres du MAM toujours en français : avec une langue autre que `fr`, les arbres portent leur nom anglais (« Sulfur »), écrit à la main comme le français.

Points clos par `feat/maximise-sweep-1e6` (D-75, 2026-11-29) :
- Marge de D-75 vérifiée sur 8 cas seulement : `RealGameLimitsTest` balaie les 143 items produits par une recette, sources à 1e6, en MAXIMISE et en FIXED, sans exception.
- `UNBOUNDED` près de 1e9 non réexaminé à 1e6 : seuls l'eau et la matière photonique excitée sont illimitées, à raison (aucune ressource plafonnée ne les limite) ; aucun conseil d'ajouter un plafond déjà présent.

Point clos par `feat/lambda-scale-message` (2026-11-29) :
- Échelle de λ (T7), message sans le palier : quand aucun palier n'aboutit, la rupture levée nomme le palier et le λ qui ont rompu, en plus de l'état et du niveau. Le reste du point (rupture au premier niveau, mutant non testable) reste ouvert.

Points clos par `feat/container-jvm-health` (D-51 et D-53 révisées, 2026-11-29) :
- `JAVA_TOOL_OPTIONS` seul porteur du tas : `-XX:MaxRAMPercentage=50` est dans l'`ENTRYPOINT`, un `JAVA_TOOL_OPTIONS` redéfini ne le perd plus.
- Healthcheck sensible à l'espace disque : l'indicateur est coupé, un disque plein ne rend plus le conteneur `unhealthy`.

Points clos par `feat/catalog-docs-dir` (D-113 révisée, 2026-11-29) :
- Fichier de structure de nom fixe : `en-US.json` est trouvé à la casse près, comme le fichier de langue (`en-us.json` sous Linux).
- Dossier de l'hôte créé vide par Docker Desktop : le démarrage dit « Le dossier … est vide : les fichiers du jeu n'y sont pas. » au lieu de « en-US.json introuvable ».

Points clos sans correction par `docs/conclude-open-points` (2026-11-29), limites acceptées pour de bon :
- Conception, plancher de précision du figement (T6) : la piste ne valait que si d'autres ruptures apparaissaient ; aucune depuis T7.
- Solveur :
  - Poussière résiduelle (T5) : 3 plans sur 644 gardent des recettes sous 10⁻⁴ × la plus grande, sans effet visible en jeu.
  - Nettoyage de la poussière (T5), filtre par coûts réduits (T2), cibles à plus de 10¹⁰ d'écart : limites numériques d'un LP en double précision, sans cas réel (les cibles du jeu tiennent en quelques ordres de grandeur).
- Recherches du MAM :
  - Table des arbres écrite à la main (D-96) : `RealGameMamResearchTest` signale toute recherche tombée dans « Autres » ; les noms des arbres n'existent pas dans les fichiers du jeu.
  - Machines non liées au palier, items ramassés (tissu, carburant ionisé, éclats de puissance, protéines) : conformes au jeu, comme pour les alternatives et les sources hors recette.
  - Recherches « Discontinued - … » gardées : c'est D-95.
  - Diagnostic combiné recherche et palier (D-112) : aucune recherche suggérée quand le palier bloque aussi, le message reste juste ; « Discontinued » est repéré par son nom anglais, que le jeu ne traduit pas.
- Serveur MCP :
  - Erreur grave hors de `guarded` (D-111) : aucun déclencheur connu.
  - stdin fermé juste après les requêtes : un vrai client MCP garde stdin ouvert.
  - Refus d'un plafond sans article, langues mêlées en anglais : les messages sont en français par règle du projet.
  - MAXIMISE, proportions sur 15 ordres de grandeur : hors de tout usage réel.
  - Plafonds partiels : conforme au jeu (le Converter), dit par la description de l'outil.
- Client :
  - Recherches cochées perdues au rechargement : choix de produit, comme pour tout le formulaire.
  - Échec de `GET /api/mam-research` seul : impossible avec le compose, qui démarre le front après un back sain.
  - Réinitialiser pendant le chargement du catalogue : préexistant, fenêtre de quelques millisecondes.
  - Bandeau d'instantané et lecteur d'écran : `role="alert"` standard, non vérifiable sans lecteur d'écran.
  - Alternative ajoutée devenue proposée : c'est la règle de D-109.
  - Libellés encore confondus, nom seul hors du panneau Objectif (D-110) : aucun nom en double dans les vraies données.
  - Zone vide pendant l'attente de la police (D-104) : inatteignable avec les polices embarquées (D-66).
  - Parcours OpenAPI partiel (D-107) : `OpenApiContractTest` voit toute dérive d'`openapi.json`.
  - 404 d'un nom haché sans `Cache-Control`, règle des fichiers hachés large (D-67) : voulus ; `public/` ne contient que `favicon.ico`.
  - Erreur serveur sur un plafond qui bloque la bascule de mode, bandeau « Production illimitée » maintenu (D-81) : le texte reste juste et le focus va au champ en erreur.
- Conteneurisation :
  - `X-Forwarded-*` toujours cru, reverse proxy qui réécrit `Host` : liaison à 127.0.0.1, sans écriture ni authentification ; seule la décision CORS en dépend.
  - amd64 seulement en CI : aucun serveur ARM visé.
  - SELinux sans `selinux: z` : signalé dans `.env.example`, hors des machines visées.
  - API non compressée en direct sur le back : ce port sert au développement et à Swagger, le front compresse.
  - Caches `RUN --mount=type=cache` non exportés, images épinglées par étiquette : coût de CI seulement.
  - Relais nginx (`/API` en autre casse, 502 de quelques secondes après la recréation du back) et ordre de démarrage dans Docker Desktop : comportements de nginx et de Docker.
  - Routes d'Angular avec un point ou un segment haché : aucune route concernée (`''` et `**`).

Point clos par `feat/search-nfkd` (2026-11-29) :
- Repli de la recherche : `normalize` décompose en NFKD, si bien que la pleine chasse (« ｐｅｔｒｏｌｅ »), les ligatures (« ﬁ ») et les exposants (« ² ») sont aussi repliés ; la table de D-111 reste pour ß, œ, ø, ł…

Point clos par `feat/docker-smoke-api` (2026-11-29) :
- Test de fumée Docker sans `GET /api/resources` ni MAXIMISE : `docker.yml` lit aussi `/api/resources` et `/api/mam-research` à travers le front, calcule un plan MAXIMISE borné par un plafond (goulot `CAP`) et vérifie que le 422 `unbounded-plan` de l'eau est relayé tel quel.

Points clos par `feat/mcp-small-points` (D-113, 2026-11-29) :
- Langue sensible à la casse : le fichier de langue est trouvé à la casse près (`en-us` trouve `en-US.json` sous Linux), pour le MCP et le REST.
- Message de l'eau : le refus d'un plafond sur une ressource brute qui n'est pas une source libre nomme l'item, au lieu de parler toujours de l'eau.

Points clos par `feat/mam-missing-research` (D-112, 2026-11-29) :
- Diagnostic sans la recherche manquante : le message `UNREACHABLE` nomme les recherches du MAM qui débloqueraient la cible (REST et MCP, ids en plus dans le MCP).
- Pas de prérequis, sa conséquence visible : le carburant de fusée avec la seule « Carburant de fusée » cite « Charbon compacté » et « Turbocarburant » au lieu d'une boucle. Les prérequis eux-mêmes restent à la charge du joueur (D-94).

Points clos par `feat/mcp-robustness` (D-111, 2026-11-29) :
- Exception inattendue au démarrage du MCP : toute erreur de chargement a son message français et sa correction sur stderr, puis la trace (code 1).
- Erreurs graves de la JVM dans un outil : un débordement de pile ou un manque de mémoire répondent « Erreur interne du serveur. », le serveur reste en vie.
- Recherche : ß, æ, œ, ø, ł, đ, ð, þ et ı sont repliées ; la longueur minimale compte les lettres et chiffres (points de code), si bien qu'un emoji seul ou « -- » sont refusés au lieu de répondre une liste vide.

Points clos par `feat/web-polish-open-points` (D-109, D-110, 2026-11-29) :
- Chip poussée hors du repli par un ajout : la fenêtre ne compte que les alternatives proposées pour l'objectif ou le plan, une chip ajoutée par le champ s'affiche sans en cacher une autre (D-109).
- Deux options de même nom indiscernables : les items de même nom portent leur forme (« (liquide) »), aussi accepté à la saisie (D-110).
- « N débloquables via les disques durs » qui compterait les alternatives accordées par une recherche : le libellé est juste, pas de changement. `Recipe.alternate` vaut vrai exactement quand un schematic `ALTERNATE` (disque dur) débloque la recette (`GameCatalog.checkProvenance()`) ; les 4 alternatives qu'une recherche accorde aussi, directement ou par un schematic qu'elle accorde (charbon de bois, charbon de biomasse, turbocarburant conditionné et non conditionné), s'obtiennent donc aussi par disque dur. Vérifié sur les vraies données : 109 recettes `alternate`, et aucun nom d'item en double en anglais ni en français (D-110 est préventif).

Points clos par `feat/web-form-open-points` (D-108, 2026-11-29) :
- Mode choisi pendant le chargement du catalogue écrasé par la restauration : changer de mode compte comme une saisie, et « Réessayer » ne restaure alors rien.
- Erreur du serveur effacée sans envoi : si une autre erreur bloque la soumission, l'erreur du serveur est remise et reste affichée.
- Instantané refusé en silence : une sauvegarde illisible affiche un bandeau d'avertissement jusqu'au calcul suivant ou à Réinitialiser.

Points clos par `feat/web-graph-open-points` (D-103 à D-107, 2026-11-29) :
- Vue du plan pas encore chargée (D-92) : « Réessayer » garde le formulaire et le mode dans `sessionStorage` et recalcule après le rechargement ; « Plan calculé » n'est plus annoncé quand la vue manque ; `web.yml` vérifie aussi dagre (D-103). La barre « Chargement de la vue du plan… » sous les cartes, quand le calcul revient avant le préchargement, est le comportement voulu : pas de changement.
- Police des libellés chargée après le premier rendu, qui effaçait un zoom : le graphe attend la police (1 s au plus) avant sa première mise en page et n'est plus recréé (D-104).
- Mesure figée : un chargement de police qui échoue est redemandé au plan suivant (D-104). Un changement de police CSS en cours de session (aucun thème ne la change) et une police refusée par le canvas (elle vient d'un style calculé) restent inatteignables : pas de changement.
- Item retrouvé par son nom affiché : les options ont l'id pour valeur (`displayWith`), un nom ambigu tapé à la main est refusé (D-105).
- Erreur de champ du serveur qui bloquait le renvoi de la même valeur : levée à chaque soumission (D-106).
- `OpenApiConfig.REQUEST_SCHEMAS` à tenir à jour : les schémas de requête sont détectés depuis les `requestBody` (D-107).

Points clos par `feat/mam-research` et `feat/web-mam-research` (D-94 à D-101, 2026-11-29) :
- Recherches du MAM inaccessibles par l'API : le joueur coche ses recherches une à une, par le REST (`mamResearchIds`, `GET /api/mam-research`), le MCP (`list_mam_research`) et la section « Recherches du MAM » du panneau Objectif ; leurs recettes, alternatives accordées comprises, deviennent utilisables.
- Alternatives accordées par une recherche cochée, case décochée alors que le plan les utilise (revue Opus de la PR 1) : elles s'affichent dans un groupe à part, surligné et inactif, « Acquises par une recherche du MAM cochée » (D-100).

Point clos par `feat/graph-minimap-always` (D-93, 2026-11-29) :
- Mini-carte masquée sans bouton : le bouton reste dans la barre, inactif mais focalisable (`aria-disabled`) quand la mini-carte n'est pas proposée. Le focus n'est plus perdu quand un réajustement la retire, et `aria-pressed` annonce toujours le choix « masquée ».

Points clos par `feat/planner-bundle` (D-92, 2026-11-29) :
- Bundle lazy de `planner/` alourdi par Foblex et dagre (835 ko bruts, 158 ko transférés) : la vue du plan est un bloc `@defer` préchargé au repos. Le formulaire ne charge plus que 325 ko bruts (52 ko transférés) ; mesuré en serveur sans HMR, le chunk du graphe arrive avant le premier calcul.
- Pas de déplacement à un doigt sur écran tactile : limite assumée, pas de changement. Un doigt fait défiler la page (D-45) ; déplacer le graphe à un doigt capterait le défilement d'une zone de 360 à 480 px, et le geste ne peut pas être vérifié sans appareil. Le pincement zoome, la barre et le Tableau restent.

Point clos par `feat/graph-minimap-toggle` (D-91, 2026-11-29) :
- Mini-carte posée sur le graphe, qui pouvait masquer un nœud : un bouton de la barre et la touche `m` la masquent, choix gardé d'un plan à l'autre et au passage par le Tableau, sans réajustement. Tant qu'elle est affichée, elle couvre toujours le coin bas droit.

Point clos par `feat/graph-label-measure` (D-90, 2026-11-29) :
- Largeur des libellés de liens estimée à 7 px par caractère : elle est mesurée avec la police réelle. Sur le plan de 10 Ordinateurs/min, chaque place réservée vaut la largeur rendue arrondie + 12 px (« Résidus de pétrole lourd · 160 m³/min » : 257 px contre 271 estimés), sans débordement.

Point clos par `fix/graph-scrollbar-refit` (D-89, 2026-11-29) :
- Réajustement sur une barre de défilement : `scrollbar-gutter: stable` réserve sa place. Mesuré avec des barres classiques de 17 px : la zone garde sa largeur et le zoom de l'utilisateur reste ; sans la règle, la zone perd 17 px et l'échelle retombe de 0,80 à 0,49.

Points clos par `feat/graph-links-resize` (D-87, D-88, 2026-11-29) :
- Libellés de liens qui se chevauchent sur les plans denses et les boucles : les liens suivent le tracé de dagre et les libellés sont des nœuds posés à la place que dagre leur réserve. 0 chevauchement mesuré sur les lingots d'aluminium et sur le Superordinateur avec toutes les alternatives.
- Pas de réajustement au redimensionnement de la fenêtre : un `ResizeObserver` sur la zone réajuste le plan.

Point clos par T8 (2026-11-27) :
- LP de λ non borné en mode fixe ({LiquidTurboFuel 9 × 10⁷, SpaceElevatorPart_9 0,5}, [POWER], base MAX, ε = 1 %, contre-épreuve de T5) : avec la borne λ ≤ 1, ojAlgo rendait UNBOUNDED à tort (IllegalStateException). Cette borne est redondante en mode fixe (on n'arrive au LP de λ que si λ = 1 est infaisable, pourvu que le premier niveau, avec presolve, et le LP de λ, sans presolve, soient d'accord) : un LP UNBOUNDED y est repris sans elle, λ ramené à 1 au plus ; la borne reste la règle. Cause probable : le rapport d'environ 1,8 × 10⁸ entre les cibles (le cas redevient optimal en le réduisant), donc un symptôme du point ouvert « Cibles d'ordres de grandeur très différents ». Le cas donne le λ et le goulot du mode maximiser ; 8 000 demandes aléatoires réelles, 0 exception, une seule reprise. Limite : la reprise ne se déclenche que sur UNBOUNDED ; un faux état d'une autre nature avec la borne (non optimal → λ = 0 sans goulot) ne serait pas repris.

Point clos par T6 (2026-11-22) :
- Niveau suivant infaisable avec une cible minuscule ({QuartzCrystal 10⁻³}, [WR, POWER, MACHINES]) : le presolve d'ojAlgo fixait la dernière recette au milieu d'un intervalle plus étroit que sa tolérance, au-delà du figement. Un niveau k > 0 non optimal est repris sans presolve ; le presolve reste la règle (sans lui, {MotorLightweight 0,005/min} échouait).

Points clos par l'étape 3 (spec du solveur, 2026-11-21) :
- Duaux d'ojAlgo pour les goulots (T3) : `getDualValues()` (rattachés aux expressions) et `getReducedGradient()` (plafonds), au signe documenté (variation de l'optimum par unité de hausse de la limite active). Le presolve les faussait (borne implicite resserrée) : le LP de λ est résolu sans presolve.
- Échelle de la marge absolue du figement : le critère des ressources est exprimé en **ppm de la carte** (T2), la marge vaut 1e-6 × min(1, plus petite cible) dans l'unité du niveau.
- Surplus des sources libres : **interdit** (S3-4). Items sans source : **diagnostic préalable au LP** qui les nomme (S3-5).
- Tolérance du figement lexicographique : **ε = 1e-6 relatif, configurable** (S3-6).
- Poids de rareté : **1 / maximum de la carte** (S3-2), table livrée en T1.
- Présentation d'un cycle : **graphe de flux seul en v1** (S3-7), pas de vue en arbre.
