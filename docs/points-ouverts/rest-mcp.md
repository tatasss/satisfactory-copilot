# Points ouverts — REST et MCP

- **Recherches du MAM (`feat/mam-research`, `feat/web-mam-research`, D-94 à D-101 ; limites acceptées)** :
  - **Table des arbres écrite à la main** (`MamTree`, D-96) : un arbre ajouté par une mise à jour du jeu, ou un préfixe renommé, range ses recherches dans « Autres » sans échec ; `RealGameMamResearchTest` vérifie qu'aucune n'y tombe sur la version du 2026-11-29. Les noms français des arbres ne viennent pas des fichiers du jeu.
  - **Machines non liées au palier** : une recherche peut débloquer une recette dont la machine arrive à un palier plus haut (le mélangeur du carburant de fusée), comme les alternatives.
  - **Items ramassés** : le tissu, le carburant ionisé, les éclats de puissance ou les protéines restent inatteignables avec leurs recherches, car le mycélium, les limaces de puissance et les restes de créatures ne sont produits par aucune recette ni source libre.
  - **Recherches « Discontinued - … »** gardées (D-95) : elles ne débloquent rien de nouveau.
  - **Noms des arbres toujours en français** (D-96, revue Opus) : avec `COPILOT_GAME_DATA_LOCALE=en-US`, « Soufre » côtoie des recherches et des recettes en anglais.
  - **Diagnostic des recherches manquantes** (D-112, revue Dylan Dog) : si une cible est verrouillée à la fois par une recherche et par le palier (ou une alternative), aucune recherche n'est suggérée, même utile ; une recherche retirée du jeu est repérée par son nom anglais « Discontinued », que les fichiers du jeu ne traduisent pas.
  - **Tri dans un arbre non testé sur la fixture** (revue Opus) : la fixture n'a qu'une recherche par arbre proposé ; le tri par nom puis id et la place d'« Autres » ne sont testés que sur `MamTree` et sur les vraies données (aucune n'y tombe).

- **REST MAXIMISE (`feat/rest-maximise`, revues Dylan Dog et Opus du 2026-11-28 ; limites acceptées)** :
  - **Marge de D-75 vérifiée sur 8 cas seulement** (`RealGameLimitsTest`, ceux qui rompaient à 1e9) : le balayage des 182 items du solveur ne tourne qu'aux maxima de la carte. Piste : le relancer une fois avec toutes les sources à 1e6.
  - **Test de fumée Docker** : `docker.yml` n'appelle ni `GET /api/resources` ni une requête MAXIMISE ; le relais nginx de `/api/` est générique.
- **Serveur MCP (`feat/mcp-server`, revue Dylan Dog du 2026-11-28 ; limites acceptées en v1)** :
  - **Erreur grave hors de `guarded`** (D-111, revue Dylan Dog) : un `StackOverflowError` ou un `OutOfMemoryError` pendant `toResult` (construction du `CallToolResult`), la sérialisation par le transport ou le `LOG.error` lui-même ne serait pas traduit ; aucun déclencheur connu. Si l'erreur survient dans l'initialiseur statique d'une classe chargée tard (ojAlgo), les appels suivants lèvent `NoClassDefFoundError`, que `guarded` laisse sortir (revue Opus).
  - **Repli de la recherche** (D-111, revue Opus) : NFD ne replie ni les ligatures (« ﬁ »), ni la pleine chasse (« ｐｅｔｒｏｌｅ »), ni les exposants ; NFKD les couvrirait, en complément de la table.
  - **stdin fermé juste après les requêtes** (usage scripté) : le serveur s'arrête à la fin de stdin et peut perdre des réponses encore en cours. Un vrai client MCP garde stdin ouvert.
  - **Fichier de structure de nom fixe** (D-113, revue Dylan Dog) : `en-US.json` reste cherché sous ce nom exact ; sous Linux, un dossier qui n'a que `en-us.json` donne « introuvable », alors que ce nom est accepté comme fichier de langue. Le refus d'un plafond met le nom localisé en tête, sans article (« Eau n'a pas de plafond ») ; en anglais, il mêle les langues (« Water n'a pas de plafond »).
  - **MAXIMISE aux extrêmes** :
    - des proportions sur 15 ordres de grandeur donnent « Plan impossible » sans cause ;
    - un plafond proche de 1e9 sur une ressource multipliée par les recettes pouvait donner `UNBOUNDED`, avec le conseil d'ajouter un plafond qui existe déjà ; les plafonds sont désormais bornés à 1e6 (D-75), mais le cas n'est pas réexaminé. Il vaut aussi pour le 422 `unbounded-plan` du REST (D-73).
  - **Plafonds partiels** : une ressource sans plafond saisi garde le maximum de toute la carte. Au palier 9, le Converter transforme d'autres minerais en minerai de fer, si bien que « 480 de fer et 240 de cuivre » donne 262 ordinateurs/min, limités par le pétrole brut. C'est conforme au jeu, mais surprenant ; la description de l'outil le dit.
