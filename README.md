# Satisfactory Copilot

Copilote d'usine pour le jeu **Satisfactory**, en deux écrans :
- **Planificateur** : on choisit un item et un débit (« 10 ordinateurs par minute ») et l'application calcule la chaîne de production : quelles recettes utiliser, combien de machines, à quelle horloge, quelle puissance consommer, quelles ressources extraire et que faire des sous-produits.
- **Mon usine** : on dépose sa sauvegarde (`.sav`) et l'application montre l'état réel de son usine, **sans aucune saisie** : ce qui est produit et consommé, les machines arrêtées et pourquoi, l'électricité. La même sauvegarde remplit la progression du planificateur.

Les données viennent directement des fichiers du jeu (`CommunityResources/Docs/*.json`), en français. Le calcul est fait par un solveur de **programmation linéaire**, et non par une expansion en arbre recette par recette : il gère les sous-produits, les boucles et le choix entre plusieurs recettes.

![Plan de production de 60 plastiques par minute : vue Graphe](docs/images/plan-graphe.png)

*Vue Graphe : 60 plastiques/min. Le résidu de pétrole lourd est raffiné en coke de pétrole, envoyé à l'AWESOME Sink (pointillés orange).*

![Plan de production de 10 ordinateurs par minute : vue Tableau](docs/images/plan-tableau.png)

*Vue Tableau : 10 ordinateurs/min, avec le nombre de machines, l'horloge proposée et la puissance de chaque étape.*

## Fonctionnalités

### Planificateur

- **Objectif** : un item et un débit par minute ; les recettes disponibles sont celles du palier atteint (9 par défaut).
- **Progression** : les recherches du MAM se cochent une à une, ou toute la progression (jalons, MAM, alternatives possédées) s'importe d'une sauvegarde en un clic.
- **Recettes alternatives** : activées une à une ; l'application propose celles qui concernent l'objectif et les items du dernier plan.
- **Plan optimal** : le solveur minimise d'abord les ressources brutes pondérées par leur rareté, puis d'autres critères dans l'ordre (puissance, nombre de machines).
- **Machines et horloge** : nombre exact de machines, proposition « ⌈n⌉ machines à x % », puissance à l'horloge proposée.
- **Sous-produits** : réutilisés dans la chaîne quand c'est possible, sinon envoyés à l'AWESOME Sink avec les points gagnés.
- **Objectif inatteignable** : le solveur calcule la fraction atteignable (λ), rend le plan partiel et nomme les goulots (plafond d'une ressource, surplus interdit).
- **Deux vues** : un graphe de flux (zoom, mini-carte, orientation horizontale ou verticale) et un tableau, son équivalent accessible.
### Mon usine

- **Lecture de la sauvegarde dans le navigateur** : le `.sav` ne quitte jamais la machine. Il est lu dans un Web Worker, et seul un **relevé d'usine** de quelques dizaines de Ko (machines, recettes, horloges, productivité mesurée par le jeu, inventaires, positions) part au serveur, qui calcule le tableau (D-114). Une partie de 165 machines se lit en moins d'une seconde.
- **Un accordéon de quatre sections**, chacune avec un **résumé chiffré** visible même refermée : l'état de toute l'usine se lit d'un coup d'œil.
  - **Assistant** : voir plus bas.
  - **Bilan par item** : produit, consommé et net par minute, les items en déficit en tête ; recherche par nom et pagination à la hauteur de l'écran.
  - **Machines arrêtées ou sous-utilisées** : regroupées par recette, avec la production perdue, la **cause** (« En manque d'entrée : Lingot de fer », « Sortie bloquée ») et la position de chaque machine pour la retrouver dans le jeu ; les foreuses et extracteurs avec leur ressource.
  - **Électricité** : production des générateurs, consommation des machines selon la loi de l'horloge, et l'écart entre les deux.
- **Honnête sur ce qu'il ne sait pas** : la pureté des nœuds n'est pas dans la sauvegarde, donc la production des foreuses est affichée « inconnue » plutôt que fausse ; les machines non mesurées ou inconnues du catalogue sont comptées à part, jamais cachées.
- **Impression** en noir sur blanc, bilan complet.
- **Assistant** : un chat de diagnostic sur la sauvegarde chargée, en lecture seule, premier panneau de l'accordéon. Il s'appuie sur les mêmes outils que le serveur MCP : les plans sont calculés par le solveur, jamais par le modèle. Réponses en français, modèle et effort au choix, coût en tokens affiché sous chaque réponse. Il demande une clé API (voir « Configurer l'assistant »).

### Pour les développeurs et les IA

- **API REST** documentée par Swagger : `GET /api/items`, `GET /api/alternate-recipes`, `GET /api/resources`, `GET /api/mam-research`, `POST /api/plans` (progression exacte par `schematicIds`), `POST /api/factory-reports` (relevé d'usine → tableau).
- **Serveur MCP** : une IA (Claude Code, Claude Desktop) cherche les items, consulte les alternatives et calcule des plans, y compris « combien au maximum avec mes ressources ? » (mode MAXIMISE et plafonds saisis, pour l'instant réservés au MCP).

## Démarrage rapide

Il faut Docker et une installation du jeu, dont l'application lit le dossier `CommunityResources/Docs`. Ces données ne sont jamais copiées dans l'image : elles sont montées en lecture seule.

```powershell
Copy-Item .env.example .env   # puis renseigner SATISFACTORY_DOCS_DIR
docker compose up -d --build
```

- client : http://localhost:8090 (planificateur) et http://localhost:8090/usine (Mon usine) ; les sauvegardes du jeu sont dans `%LOCALAPPDATA%\FactoryGame\Saved\SaveGames`
- API et Swagger : http://localhost:8091/swagger-ui.html

Pour développer sans Docker, voir les `CLAUDE.md` de [copilot-app](copilot-app/CLAUDE.md) (API sur `:8080`) et de [copilot-web](copilot-web/CLAUDE.md) (`npm start` sur `:4200`). Le build Java utilise le wrapper Maven et Java 25 :

```powershell
.\mvnw.cmd -q verify
```

### Utiliser le solveur depuis une IA (MCP)

Le serveur MCP est un jar lancé par le client en stdio. Il faut Java 25 sur le `PATH` et la variable `SATISFACTORY_DOCS_DIR` dans l'environnement du client.

```powershell
.\mvnw.cmd -q -pl copilot-mcp -am package -DskipTests
```

- **Claude Code** : le [`.mcp.json`](.mcp.json) du dépôt déclare le serveur `satisfactory-copilot`. Lancer `claude` dans ce dossier et approuver le serveur.
- **Claude Desktop** : ajouter dans `claude_desktop_config.json` une entrée `"satisfactory-copilot": {"command": "java", "args": ["-jar", "<chemin du dépôt>/copilot-mcp/target/copilot-mcp.jar"], "env": {"SATISFACTORY_DOCS_DIR": "<dossier CommunityResources/Docs>"}}`.
- Si le `java` du `PATH` n'est pas en version 25, mettre son chemin absolu dans `command`.
- Sous Windows, le serveur lancé verrouille son jar : désactiver le serveur (`/mcp` dans Claude Code) avant de relancer un build Maven.
- Claude Code signale `${SATISFACTORY_DOCS_DIR}` comme variable manquante si elle n'est pas définie dans l'environnement où il est lancé.

Outils : `search_items`, `list_alternate_recipes`, `list_mam_research` et `plan_production`. Ce dernier accepte les modes `FIXED` et `MAXIMISE`, des plafonds `resourceLimits`, et les recherches du MAM faites (`mamResearchIds`), cochées une à une. Le détail est dans [copilot-mcp/CLAUDE.md](copilot-mcp/CLAUDE.md).

## Configurer l'assistant

L'assistant appelle l'API Claude avec **votre** clé, côté back : la clé n'est jamais dans le client. Sans clé, il se déclare indisponible et le reste de l'application marche.

- **Avec Docker** : renseigner `ANTHROPIC_API_KEY` dans `.env`, qui n'est jamais commité. **`.env` n'est relu qu'à la création du conteneur** : après l'avoir modifié, lancer `docker compose up -d back` (ni « Restart » de Docker Desktop ni `docker compose restart` ne le relisent). **En développement**, c'est une variable d'environnement du compte ou de la configuration de lancement : redémarrer le back avec elle.
- **Clé** : utiliser une clé dédiée à l'appli, dans un espace de travail de la console Anthropic avec une limite de dépense mensuelle et sans recharge automatique. En cas de fuite, **révoquer la clé** : la supprimer dans un commit suivant ne suffit pas, elle reste dans l'historique.
- **Modèle et effort** : `ANTHROPIC_MODEL` (`claude-haiku-5-5`, `claude-sonnet-5-5` par défaut, `claude-opus-5-5`) et `ANTHROPIC_EFFORT` (`low`, `medium` par défaut, `high`, `xhigh`, `max`). Les deux se changent aussi dans le chat.
- **Limites** : 6 tours d'outils par question, 20 échanges par conversation, 2 questions simultanées.
- **Attention** : avec `COPILOT_BIND` ou `COPILOT_BACK_BIND` à `0.0.0.0`, tout le réseau peut poser des questions à l'assistant à vos frais. Il n'y a pas d'authentification.

```powershell
# dans .env
ANTHROPIC_API_KEY=<votre clé>
```

Pour contribuer, activer une fois le hook qui refuse un commit contenant une clé Anthropic :

```powershell
git config core.hooksPath .githooks
```

## Architecture

### Une architecture hexagonale découpée en modules

Le cœur métier ne connaît ni le format des fichiers du jeu, ni le solveur, ni Spring, ni HTTP. Chaque frontière est un **module Maven** : une dépendance interdite ne compile tout simplement pas.

```mermaid
flowchart LR
    sav[(".sav<br/>sauvegarde")] -. lu dans un Web Worker .-> web
    web["copilot-web<br/>Angular 22"] -- "HTTP / JSON<br/>(contrat OpenAPI)" --> app
    ai["IA<br/>Claude Code, Desktop"] -- "MCP<br/>(stdio)" --> mcp
    web -- "SSE<br/>(assistant)" --> app
    subgraph backend [Back-end Java 25]
        app["copilot-app<br/>adaptateur REST<br/>Spring Boot"]
        mcp["copilot-mcp<br/>adaptateur MCP<br/>SDK MCP Java"]
        claude["copilot-claude<br/>adaptateur sortant<br/>API Claude"]
        application["copilot-application<br/>cas d'usage et catalogue d'outils partagés<br/>Java pur"]
        gamedata["copilot-gamedata<br/>adaptateur des fichiers du jeu<br/>Jackson 3"]
        solver["copilot-solver<br/>programmation linéaire<br/>ojAlgo"]
        domain["copilot-domain<br/>modèle pur<br/>aucune dépendance"]
        app --> application
        app --> claude
        claude --> application
        mcp --> application
        application --> solver
        application --> gamedata
        solver --> domain
        gamedata --> domain
    end
    claude -. HTTPS .-> api[("API Claude<br/>clé de l'utilisateur")]
    docs[("Docs/*.json<br/>du jeu")] -. lu par .-> gamedata
```

| Module | Rôle | Ce qu'il est seul à connaître |
|--------|------|-------------------------------|
| [`copilot-domain`](copilot-domain/CLAUDE.md) | items, machines, recettes, schematics, progression | le langage du jeu, ses invariants |
| [`copilot-gamedata`](copilot-gamedata/CLAUDE.md) | lit les `Docs/*.json` et construit un `GameCatalog` | le format des fichiers du jeu (UTF-16, chaînes Unreal, litres) |
| [`copilot-solver`](copilot-solver/CLAUDE.md) | calcule les plans de production | ojAlgo et le modèle linéaire |
| [`copilot-application`](copilot-application/CLAUDE.md) | cas d'usage partagés par les adaptateurs entrants : chargement du catalogue, validation et calcul d'un plan, recherche, calcul du tableau d'une usine à partir d'un relevé, catalogue d'outils (`CopilotTools`) partagé par le MCP et l'assistant | les règles d'une demande de plan (palier, alternatives une à une, plafonds) et du tableau d'usine (débit réel, cause d'un arrêt) |
| [`copilot-claude`](copilot-claude/CLAUDE.md) | adaptateur sortant vers l'API Claude (client HTTP du JDK, flux SSE, sans SDK), appelé par `copilot-app` pour l'assistant | l'API Claude : la requête, la clé et la traduction des erreurs |
| [`copilot-app`](copilot-app/CLAUDE.md) | expose l'API REST | Spring, HTTP, les DTO, les erreurs `ProblemDetail` |
| [`copilot-mcp`](copilot-mcp/CLAUDE.md) | expose le solveur à une IA en MCP (stdio) | le SDK MCP, les schémas et les réponses des outils |
| [`copilot-web`](copilot-web/CLAUDE.md) | client Angular | l'affichage, sans aucun calcul métier, et la lecture de la sauvegarde (bibliothèque `@etothepii/satisfactory-file-parser`, isolée dans le chunk de son Web Worker) |

### Comment l'isolation est garantie

L'isolation repose d'abord sur le build, pas sur la discipline.

- **Le domaine n'a aucune dépendance**, hors tests : son POM n'en déclare aucune, et la règle est écrite dans les deux POM. Ne connaissant pas les autres modules, il ne peut pas les appeler. Ses types sont des `record` immuables, validés dans leur constructeur compact.
- **Spring est confiné à `copilot-app`** : la règle `maven-enforcer` `pas-de-spring` interdit tout groupId `org.springframework*`, même transitif ou en scope test, dans les autres modules, `copilot-application` et `copilot-mcp` compris. `copilot-app` désactive cette exécution par une phase `none` et non par une propriété : on ne peut donc pas la lever avec un `-D`.
- **Une seule version de Jackson** : la règle `un-seul-jackson` bannit Jackson 2 partout (D-25).
- **ojAlgo n'apparaît que dans `copilot-solver`** (D-12). Changer de moteur LP ne toucherait aucun autre module.
- **Tout le savoir sur le format du jeu reste dans `copilot-gamedata`**, en deux étapes : un décodeur qui valide la forme de chaque classe du jeu et échoue bruyamment (« fail loud ») en nommant le fichier, la classe et le champ fautifs, puis une correspondance vers le domaine qui ne revalide rien. Un patch du jeu qui change le format casse donc au chargement, pas en silence dans un plan faux.
- **Les types du domaine ne sont jamais sérialisés** : `copilot-app` ne renvoie que des DTO, et accède au catalogue par un port (`CatalogSource`).
- **Le format de la sauvegarde reste dans le navigateur** : le serveur ne reçoit qu'un relevé neutre, indépendant de la bibliothèque de lecture. Le jour où une mise à jour du jeu change le format, seul l'extracteur TypeScript change (D-114).
- **Le contrat HTTP est un fichier versionné** : `copilot-app/openapi.json` est écrit et vérifié par un test (D-28), et le client Angular est **généré** depuis ce fichier (D-29). Un champ renommé côté serveur casse la compilation du front.

### Un domaine qui se protège lui-même

- `GameCatalog` est la racine d'agrégat. Il refuse les identifiants dupliqués et toute recette qui pointe vers un item ou une machine inconnus, et il vérifie la provenance dans les deux sens (un schematic débloque une recette exactement quand la recette cite ce schematic). Un catalogue qui existe est donc toujours cohérent.
- Deux types de quantité qu'on ne peut pas confondre : `ItemAmount` est une quantité **par cycle** de recette, `Rate` un débit **par minute**.
- Le glossaire du domaine (item, recette, ressource brute, source libre, sinkable, progression, λ…) est dans [CONTEXT.md](CONTEXT.md), et le code en reprend les termes.

### Un solveur qui ne se croit pas sur parole

Le solveur (ADR [0001](docs/adr/0001-solveur-lp-et-graphe-de-flux.md)) pose un programme linéaire : une variable par recette disponible (le nombre de machines, fractionnaire), une contrainte de bilan par item et un plafond par ressource brute. Les critères sont combinés de façon **lexicographique** : un LP par critère, l'optimum de chaque niveau étant figé avant de passer au suivant (D-03).

Chaque plan passe ensuite par un **vérificateur indépendant** (`PlanVerifier`, D-16). Il recalcule les débits depuis les recettes du catalogue, sans réutiliser les coefficients du LP, de sorte qu'une erreur de conversion ou de signe commune au modèle ne passe pas inaperçue. Un plan refusé par le vérificateur est un bug (`IllegalStateException`), jamais un résultat.

Le résultat est un type scellé : `Plan`, `Infeasible` (inatteignable, avec plan partiel et goulots) ou `Unbounded`.

### Déploiement

Deux conteneurs construits depuis un seul `Dockerfile` (D-57) :
- `back` : `copilot-app` seul, sur un JRE 25 Alpine, utilisateur non root, healthcheck sur `/actuator/health` ;
- `front` : le client Angular servi par nginx non root, qui relaie `/api` et Swagger vers le back.

Le front ne démarre qu'une fois le back sain. Les ports sont liés à `127.0.0.1` par défaut.

## Comment ce projet est construit

Le code a été écrit avec **Claude Code**, guidé par le plugin **Sixth Sense** (TDD, revue adversariale, routage des tâches vers des agents). Le développeur fixe les règles, tranche les décisions et merge ; Claude propose, implémente et fait relire son travail. Les règles de travail sont dans [CLAUDE.md](CLAUDE.md).

### Le cycle d'une fonctionnalité

```mermaid
flowchart LR
    A[Roundtable] --> B[Décisions D-xx]
    B --> C[Spec validée]
    C --> D[TDD par tranches]
    D --> E[Revue Dylan Dog]
    E --> F[Seconde lecture Opus]
    F --> G[PR]
    G --> H[Merge par le développeur]
```

1. **Roundtable** : avant de coder, le plan est soumis à une série de questions jusqu'à une compréhension partagée. Claude s'arrête ensuite et attend le feu vert.
2. **Décisions** : chaque arbitrage reçoit un identifiant `D-xx`, résumé dans [CONTEXT.md](CONTEXT.md) et détaillé dans [docs/decisions/](docs/decisions/README.md), un fichier par décision. On retrouve ces identifiants dans le code, les tests et les commits.
3. **Spec** : une spec par étape (`.sixth-sense/specs/`), découpée en tranches livrables, avec le hors-périmètre explicite. **Aucune implémentation ne commence sans spec validée.**
4. **TDD** : chaque tranche suit le cycle rouge → vert → refactor. Le test décrit un comportement (`snake_case`, par exemple `computes_ingredient_rates_at_full_clock`) et il doit échouer pour la bonne raison avant qu'on écrive le code.
5. **Revue**, une seule fois à la fin de la fonctionnalité (voir les agents ci-dessous), puis correction des points retenus.
6. **PR** sur une branche dédiée, jamais sur `master`. Sa description résume la spec, les choix faits et le résultat des revues. Le développeur seul merge.

### Les arbitrages

Une décision se prend avec ses alternatives écartées, et elle peut être révisée par une décision ultérieure qui le dit. Quelques exemples :

- **LP plutôt qu'arbre** (D-01) : une expansion récursive ne sait ni réutiliser un sous-produit d'une autre branche, ni traiter les boucles, ni basculer vers une alternative quand une ressource est plafonnée.
- **Un spike avant de s'engager** (D-38) : Foblex Flow a été testé sur sept points dans le navigateur avant d'être adopté pour la vue Graphe, avec ngx-vflow en repli si un point bloquant échouait.
- **Révision explicite** : D-57 (deux conteneurs) révise D-52 (front servi par Spring), et D-52 le signale dans l'index.
- **MVP assumé** : la v1 est un MVP. Les questions de conception ouvertes et les limites connues du solveur sont reportées en v2, mais **écrites** dans [docs/points-ouverts.md](docs/points-ouverts.md), pas oubliées dans une PR.

Le solveur a en plus eu son **premortem** ([docs/premortem-solveur.md](docs/premortem-solveur.md)) : onze manières dont il pourrait échouer (R-01 à R-11), chacune avec sa mitigation. Le vérificateur indépendant en est issu.

### Les agents

La session principale orchestre. Elle confie les tâches à des agents choisis selon leur difficulté, pour ne pas payer un gros modèle pour une tâche simple :

| Agent | Rôle |
|-------|------|
| **session principale** | dialogue avec le développeur, roundtable, spec, découpage en tâches, intégration et PR |
| `sonnet-low` / `sonnet-medium` / `sonnet-high` | implémentation en TDD, du plus simple (tâche bien bornée) au plus complexe (refactor multi-fichiers, logique non évidente) |
| `haiku-batch` | lots de petites tâches mécaniques groupées |
| `opus-high` | jugement d'architecture sans précédent dans le code, ou tâche qui a déjà échoué deux fois au niveau inférieur |
| `smart-search` | recherche web : versions de bibliothèques, wiki du jeu (loi de l'horloge, par exemple) |
| **Dylan Dog** (`dylan-dog-triage` puis `dylan-dog-hunter`) | l'enquêteur des cauchemars. Le triage classe chaque fichier du diff par niveau de risque ; le chasseur attaque les zones risquées pour trouver les cas limites, et **chaque trouvaille doit être vérifiée** (test qui échoue, sonde, lecture du code) avant d'être confirmée. Il sert aussi aux premortems. |
| `opus-review` | seconde lecture en lecture seule de la spec ou du diff, après Dylan Dog |

Les règles de coût du projet encadrent ce routage : pas de sous-agents ni de roundtable pour une petite tâche (moins de trois fichiers, sans logique métier), Dylan Dog lancé une seule fois par fonctionnalité, jamais de lecture des fichiers du jeu de 10 Mo (les tests utilisent des fixtures), Maven en mode silencieux.

Les leçons générales tirées des revues sont gardées dans `.sixth-sense/learnings.jsonl`, par exemple : un garde « catalogue non vide » global ne détecte pas qu'une seule classe du jeu a été renommée, il faut un garde par classe.

### Les tests

- environ 360 tests JUnit 5 sur les quatre modules Java (JUnit 6 dans `copilot-app`), et des tests Vitest avec les harnesses Angular Material pour le client ;
- des tests sur les **vraies données du jeu** (`RealGameDataTest`, `RealGameSolverTest`), lancés quand `SATISFACTORY_DOCS_DIR` est défini : chargement complet, et balayage du solveur sur les 182 items dans les deux modes ;
- trois workflows de CI : `maven.yml` (back), `web.yml` (front) et `docker.yml` (build des deux images et test de fumée de toute la pile sur la fixture).

## Pour aller plus loin

| Fichier | Contenu |
|---------|---------|
| [CONTEXT.md](CONTEXT.md) | glossaire, index des décisions D-01 à D-138 |
| [docs/points-ouverts.md](docs/points-ouverts.md) | questions de conception à trancher et limites connues |
| [docs/decisions/](docs/decisions/README.md) | texte complet des décisions, un fichier par décision |
| [docs/adr/](docs/adr/) | ADR |
| [docs/premortem-solveur.md](docs/premortem-solveur.md) | risques du solveur et mitigations |
| [docs/web/sauvegarde.md](docs/web/sauvegarde.md) et [docs/web/tableau-de-bord.md](docs/web/tableau-de-bord.md) | ce que contient une sauvegarde, et l'écran « Mon usine » ; l'assistant : [docs/web/assistant.md](docs/web/assistant.md) |
| [docs/extension.md](docs/extension.md) | ce qu'il faudra faire à la sortie de l'extension du jeu |
| [CLAUDE.md](CLAUDE.md) et `*/CLAUDE.md` | règles générales, puis règles de chaque module |
| `.sixth-sense/specs/` | les specs de chaque étape |
