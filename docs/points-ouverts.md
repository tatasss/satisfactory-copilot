# Points ouverts — Satisfactory Copilot

Questions de conception à trancher et limites connues, relevées en spec ou en revue. Les décisions sont indexées dans [`CONTEXT.md`](../CONTEXT.md), les points clos sont dans [`historique.md`](historique.md).

- Chaque question laissée à l'utilisateur et chaque limite « notée sans correction » d'une revue s'ajoute ici, dans la branche de la fonctionnalité, avant la PR.
- Un point tranché ou corrigé par une fonctionnalité suivante passe dans [`historique.md`](historique.md).

## Questions de conception à trancher

Reportées en v2 (décision du 2026-11-22 : la v1 est un MVP), sauf mention contraire.

- **Horloge des machines à puissance variable (T4)** : le wiki ne dit pas comment l'horloge agit sur l'intervalle [min, max] du Converter, du Particle Accelerator et du Quantum Encoder. Hypothèse retenue : la loi (x / 100)^1,321928 s'applique aux deux bornes. À vérifier en jeu.
- **Recherches du MAM inaccessibles par l'API (revue Opus de `copilot-app`, 2026-11-27 ; **reporté en v2**)** : `Progression.upToTier` exclut le MAM et la requête n'a aucun champ pour l'ajouter. Sur les vraies données, 20 items listés par `GET /api/items` (carburant ionisé, tissu, éclat de puissance, munitions, filtres…) répondent donc toujours 422 `UNREACHABLE`, même avec toutes les alternatives. Pistes v2 : un champ de la requête pour les recherches du MAM, ou les inclure au preset de palier. **En cours (D-94 à D-99)** : le back (`feat/mam-research`) accepte `mamResearchIds` et liste les recherches proposées ; le point passe dans l'historique avec la PR du front (D-98).
- **λ cédé pour un critère secondaire (T7)** : dans l'échelle de λ, λ est de fait le premier critère ; une rupture d'un niveau suivant fait descendre d'un palier (E-01), soit 1 % de λ perdu sur le cas connu et jusqu'à 90 % au palier 0,1, sans signal dans le résultat. Alternative : rendre, au même λ, le plan déjà optimal pour les niveaux 0..k−1 et évaluer les suivants sans les résoudre ; elle couvrirait aussi le mode fixe à λ = 1 (E-02), qui lève encore une exception.
- **Plancher de précision du figement (T6)** : ε minimal (1e-6) est de l'ordre de l'arrondi du presolve d'ojAlgo. Si d'autres ruptures apparaissent, relever ε minimal (1e-5) ou donner à la marge un plancher égal à la tolérance du solveur, plutôt qu'ajouter des reprises.

## Limites connues

### Solveur (`copilot-solver`)

Risques résiduels sans correction, reportés en v2.

- **Cibles d'ordres de grandeur très différents (revue finale)** : au-delà d'un rapport d'environ 10¹⁰ entre la plus grande et la plus petite cible, le solveur traite les petits coefficients comme nuls. Le LP de λ peut alors surestimer λ (repli par paliers, λ annoncé possiblement sous-estimé) ou rompre (Infeasible λ = 0 sans goulot). {AluminaSolution 10⁷, PackagedNitrogenGas 10⁻³}, [MACHINES, POWER], où un niveau suivant devenait infaisable malgré le figement (T2, R-03), aboutit désormais dans les 24 configurations : reprise sans presolve (T6), puis palier suivant de l'échelle de λ (T7, λ sous-estimé de 1 % dans le pire cas).
- **Poussière résiduelle (T5, résidu accepté)** : sur 644 plans (182 items × 7 ordres de critères), 2 gardent des recettes juste sous le seuil de 10⁻⁴ au ε par défaut (Space Elevator Part 4, ≈ 9e-5 × la plus grande) et 1 à ε = 1 % (Silica).
- **Reprise sans presolve (T6)** : seul un état non optimal la déclenche ; un résultat « optimal » mais au-delà du figement passerait inaperçu (le vérificateur ne contrôle pas les figements). Un échec du premier niveau dû au presolve serait rapporté comme une infaisabilité, sans reprise. Le test unitaire dépend du presolve d'ojAlgo 58 : aucun test sentinelle ne signale une reprise devenue inutile après une mise à jour.
- **Échelle de λ (T7)** : une rupture au premier niveau d'un palier sort toujours de l'échelle ; le message levé ne dit pas quel palier a rompu ; le mutant « rupture aussi au premier niveau » n'est pas testable sans rupture numérique construite.
- **Nettoyage de la poussière (T5)** : le rejeu peut être infaisable (retirer la poussière demande une recette hors support) ou tomber dans le piège du presolve ; la poussière reste alors sans signal. Un plan nettoyé n'est pas réexaminé pour une nouvelle poussière. La restriction au support n'est tuée que par un test sur données réelles.
- **Filtre par coûts réduits (T2)** : à côté d'une très grosse recette, il peut exclure un vrai compromis (marge / coût réduit sous 10⁻³ × le plus grand nombre de machines), surtout à ε élevé.

### REST et MCP

- **Recherches du MAM, back (`feat/mam-research`, D-94 à D-98 ; limites acceptées)** :
  - **Table des arbres écrite à la main** (`MamTree`, D-96) : un arbre ajouté par une mise à jour du jeu, ou un préfixe renommé, range ses recherches dans « Autres » sans échec ; `RealGameMamResearchTest` vérifie qu'aucune n'y tombe sur la version du 2026-11-29. Les noms français des arbres ne viennent pas des fichiers du jeu.
  - **Pas de prérequis** (D-94) : le joueur coche chaque recherche. Le carburant de fusée demande « Carburant de fusée », « Turbocarburant » et « Charbon compacté » ; avec la seule première, le diagnostic `UNREACHABLE` parle d'une boucle (conditionné ↔ déconditionné) au lieu de nommer la recherche manquante.
  - **Machines non liées au palier** : une recherche peut débloquer une recette dont la machine arrive à un palier plus haut (le mélangeur du carburant de fusée), comme les alternatives.
  - **Items ramassés** : le tissu, le carburant ionisé, les éclats de puissance ou les protéines restent inatteignables avec leurs recherches, car le mycélium, les limaces de puissance et les restes de créatures ne sont produits par aucune recette ni source libre.
  - **Recherches « Discontinued - … »** gardées (D-95) : elles ne débloquent rien de nouveau.
  - **Noms des arbres toujours en français** (D-96, revue Opus) : avec `COPILOT_GAME_DATA_LOCALE=en-US`, « Soufre » côtoie des recherches et des recettes en anglais.
  - **Diagnostic sans la recherche manquante** (revue Dylan Dog) : le message `UNREACHABLE` nomme l'item verrouillé et cite les recherches du MAM, sans dire laquelle le débloquerait ; un client MCP doit lire `list_mam_research`.
  - **Tri dans un arbre non testé sur la fixture** (revue Opus) : la fixture n'a qu'une recherche par arbre proposé ; le tri par nom puis id et la place d'« Autres » ne sont testés que sur `MamTree` et sur les vraies données (aucune n'y tombe).
  - **Pour la PR 2 du front (D-99, revue Opus)** : `GET /api/alternate-recipes` liste aussi les alternatives qu'une recherche cochée accorde (turbocarburant, charbon enrichi). Leur case paraîtra décochée alors que le plan les utilise : les marquer « acquise par une recherche cochée » ou les retirer, à trancher dans la spec du front.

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

### Client (`copilot-web`)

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
- **Front MAXIMISE, suite (D-80 à D-84, revue Dylan Dog du 2026-11-28 ; limites acceptées)** :
  - **Une erreur serveur sur un plafond bloque le changement de mode** : tant que le plafond refusé n'est pas modifié, la bascule change le mode sans calculer (D-81) ; la section se déplie et l'erreur reste visible.
  - **Bandeau « Production illimitée » maintenu** quand « Passer en débit fixe » ne peut pas calculer : son texte reste juste (le plan n'a pas été recalculé), le focus va au champ en erreur.

### Conteneurisation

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
