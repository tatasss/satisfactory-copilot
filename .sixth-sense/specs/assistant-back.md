# Spec — Back de l'assistant de « Mon usine » (feat/assistant-back)

- Statut : **validée le 2026-12-01** (les cinq points)
- Depuis `master` @ `cd6513d` (PR #52 mergée : catalogue d'outils partagé). PR 2 sur 3 (D-137).
- **Fonctionnalité** : `copilot-application`, nouveau module `copilot-claude`, `copilot-app`, Docker, CI, doc. Revues Dylan Dog puis Opus à la fin.
- Décisions : D-126 à D-137, avec les précisions de D-129 et D-130 issues de la revue Opus de la PR 1.

## Objectif

Le back sait répondre à une question sur une usine : il reçoit le rapport d'usine, l'historique et la question, appelle l'API Claude avec les outils du copilote, et renvoie la réponse en flux. Le front (PR 3) n'est pas touché, sauf la configuration Docker.

## Architecture

```
copilot-web ──POST SSE──▶ copilot-app (AssistantController, Spring)
                              │ DTO → FactoryReport, réglages
                              ▼
                    copilot-application / assistant
                    AssistantUseCase : condensé, outils, boucle, limites
                              │ port LanguageModel
                              ▼
                    copilot-claude (ClaudeLanguageModel) ──HTTPS──▶ api.anthropic.com
```

### `copilot-application`, paquet `application.assistant` (sans Spring, sans HTTP)

- **Port `LanguageModel`** : `ModelReply stream(ModelRequest request, ModelListener listener)`.
  - `ModelRequest` : modèle, effort, `maxOutputTokens`, `system` (texte), `tools` (liste de `ToolDefinition`), `toolsEnabled` (faux pour le dernier appel, D-133), `messages`.
  - Les messages et leurs blocs sont neutres : `Text`, `ToolUse(id, name, inputJson)`, `ToolResult(toolUseId, text, error)`, et `Opaque(rawJson)` pour les blocs que l'application ne lit pas mais doit renvoyer **tels quels** dans le même tour (la réflexion du modèle et sa signature).
  - `ModelListener` reçoit les morceaux de texte au fil de l'eau.
  - `ModelReply` : les blocs de la réponse, la raison d'arrêt (`END`, `TOOL_USE`, `MAX_TOKENS`, `REFUSAL`) et l'usage (entrée, lue dans le cache, écrite dans le cache, sortie).
  - Les erreurs du fournisseur sont des `ModelException` avec un genre (`KEY_REFUSED`, `CREDIT_EXHAUSTED`, `SPEND_LIMIT`, `RATE_LIMITED` avec délai, `OVERLOADED`, `UNREACHABLE`, `BAD_REQUEST`), jamais une exception du client HTTP.
- **`FactoryDigest`** (D-128) : fonction pure `FactoryReport` + noms d'items → texte du condensé, en français, sous forme de tableaux markdown compacts :
  - le bilan, en déficit d'abord, puis les lignes à production inconnue, puis le reste ;
  - les groupes de machines sous-utilisées : machine, recette, nombre, perte, cause dominante, avec un numéro de groupe que `factory_machines` reprend ;
  - les extracteurs ;
  - l'électricité ;
  - la progression : palier, jalons, nombre de recherches du MAM, alternatives possédées ;
  - les éléments ignorés.

  Le même rapport donne toujours le même texte, au caractère près, sans date, pour le cache.
- **Outils de l'assistant** (D-129, D-130, précisions de la revue Opus) : `AssistantTools.forSave(CopilotTools tools, FactoryReport report)` donne cinq `ToolDefinition` :
  - `search_items` : tel quel ;
  - `list_alternate_recipes` : description sans `mamResearchIds` ;
  - `list_mam_research` : description sans `mamResearchIds`, présentée comme une liste de ce qui existe ;
  - `plan_production` (variante) :
    - schéma : `targets`, `mode`, `resourceLimits` seulement ;
    - liste d'arguments acceptés propre à la variante (`tier`, `mamResearchIds`, `alternateRecipeIds` ou `schematicIds` envoyés quand même sont des « argument inconnu ») ;
    - la progression du rapport est imposée : `schematicIds`, et les alternatives possédées en `alternateRecipeIds` ;
    - en cas d'échec, l'explication ne dit pas « mamResearchIds à ajouter » mais « recherches du MAM qui débloqueraient la cible : … (pas encore faites) » ;
    - pour cela, `CopilotTools` reçoit une entrée typée `planProduction(args, SaveProgress)`, sans toucher à l'outil du MCP ;
  - `factory_machines(group)` : les machines d'un groupe du condensé (productivité, horloge, cause, position en mètres), lues dans le rapport, 50 au plus par appel, avec le total.

  Les descriptions de la variante sont dans `copilot-application`, en anglais.
- **`AssistantUseCase.answer(AssistantQuestion, AssistantListener)`** :
  - **Entrées** : rapport, historique (paires question et réponse, texte seul, D-133), question, modèle, effort.
  - **Contrôles avant tout appel**, chaque refus étant une `InvalidAssistantRequestException` avec erreurs par champ :
    - modèle dans la liste permise, effort dans `low` / `medium` / `high` / `xhigh` / `max` ;
    - question non vide, d'au plus 2 000 caractères ;
    - 19 échanges au plus dans l'historique, sinon « Conversation trop longue » (D-133, D-134).
  - **Requête** :
    - le `system` est le prompt fixe plus le condensé ;
    - les messages sont l'historique, en texte seul, puis la question ;
    - les cinq outils, toujours dans le même ordre ;
    - au plus 8 000 tokens de sortie.
  - **Boucle** :
    - tant que le modèle s'arrête sur `TOOL_USE` et que moins de 6 tours d'outils ont eu lieu, le cas d'usage exécute chaque appel (dans l'ordre, sur le fil de la requête), annonce l'outil à l'écouteur (« Calcul d'un plan… », « Recherche d'items… »…), puis ajoute la réponse complète du modèle (blocs `Opaque` compris) et un seul message de résultats ;
    - au-delà, il fait un dernier appel avec `toolsEnabled = false`.
    - Un outil qui échoue renvoie son texte d'erreur au modèle comme résultat en erreur, pas à l'utilisateur.
  - **Fin** : l'écouteur reçoit `done` avec :
    - le modèle et l'usage cumulé des appels ;
    - le nombre d'outils appelés ;
    - l'arrêt : `END`, `MAX_TOKENS` (« réponse coupée ») ou `REFUSAL` (D-134).
  - **Interruption** : si l'écouteur signale que le client est parti, la boucle s'arrête, sans nouvel appel ni outil (D-136).
- **Prompt système** (texte fixe, en français) :
  - tu es l'assistant de diagnostic de Satisfactory Copilot, pour une usine décrite par le condensé ci-dessous ;
  - tu réponds en français, concis, en markdown simple (listes, tableaux courts), sans HTML ;
  - tu n'inventes aucun chiffre : ceux du condensé, ou ceux d'un outil, avec leur unité ;
  - pour proposer une correction chiffrée, tu appelles `plan_production` ; il suit la progression du joueur ;
  - tu dis quand une information manque, par exemple la pureté des nœuds (D-117) ou le carburant des générateurs (D-124) ;
  - tu ne parles que de l'usine et du jeu.

### Nouveau module `copilot-claude` (adaptateur sortant, sans Spring)

- Dépend de `copilot-application` et de Jackson 3. Aucun SDK : `java.net.http.HttpClient` (D-127). Il est soumis aux règles enforcer `pas-de-spring` et `un-seul-jackson`.
- **`ClaudeLanguageModel implements LanguageModel`**, construit avec la clé, l'URL de base (`https://api.anthropic.com` par défaut, changeable pour les tests) et des délais (connexion 10 s, inactivité du flux 120 s).
- **Requête** : `POST /v1/messages` avec `stream: true`, en-têtes `x-api-key` et `anthropic-version`. Le corps contient :
  - `model`, `max_tokens`, `output_config.effort` ;
  - `thinking: {type: "adaptive"}` ;
  - `system`, en bloc avec `cache_control` éphémère ;
  - `tools` (nom, description, `input_schema`), avec `cache_control` sur le dernier ;
  - `tool_choice` `auto`, ou `none` pour le dernier appel : les outils restent déclarés, pour garder le cache ;
  - `messages`.

  Il n'y a ni `temperature` ni appel d'outil forcé (D-132).
- **Flux** : lecture des lignes SSE (`message_start`, `content_block_start` / `_delta` / `_stop`, `message_delta`, `message_stop`, `ping`, `error`).
  - Le texte part à l'écouteur au fil de l'eau.
  - `input_json_delta` est assemblé par bloc.
  - Les blocs `thinking` et leurs `signature_delta` sont reconstitués et rendus en `Opaque` exact.
  - Un événement `error` en cours de flux devient une `ModelException`.
- **Erreurs** (D-134) :

  | Réponse de l'API | Genre |
  |---|---|
  | 401 | `KEY_REFUSED` |
  | 402 `billing_error` | `CREDIT_EXHAUSTED` |
  | 429 avec `enforced_spend_limit_reached` | `SPEND_LIMIT`, nouveau : « Limite de dépense mensuelle atteinte » |
  | 429 | `RATE_LIMITED`, avec `retry-after` |
  | 529 et 5xx | `OVERLOADED` |
  | délai ou réseau | `UNREACHABLE` |
  | 400 | `BAD_REQUEST`, journalisé en détail |

  Le `request-id` est journalisé, la clé jamais.
- L'historique allégé est permis par l'API (vérifié dans sa documentation) : retirer **toutes** les réflexions des tours passés laisse la vérification d'historique valide. Dans un même tour, la réponse est rejouée sans retouche.

### `copilot-app`

- **Réglages** `copilot.assistant.*` (`AssistantProperties`), surchargeables par variables :

  | Réglage | Variable | Valeur par défaut |
  |---|---|---|
  | `api-key` | `ANTHROPIC_API_KEY` | vide = assistant indisponible |
  | `model` | `ANTHROPIC_MODEL` | `claude-sonnet-5-5` |
  | `effort` | `ANTHROPIC_EFFORT` | `medium` |
  | `allowed-models` | — | `claude-haiku-5-5`, `claude-sonnet-5-5`, `claude-opus-5-5` |
  | `max-tool-rounds` | — | 6 |
  | `max-output-tokens` | — | 8000 |
  | `max-exchanges` | — | 20 |
  | `max-question-length` | — | 2000 |

  Un modèle ou un effort par défaut hors liste fait échouer le démarrage, avec un message en français.
- **`GET /api/assistant`** renvoie `{available, defaultModel, defaultEffort, models: [{id, name}], efforts: [...], maxExchanges, maxQuestionLength}`, sans jamais la clé (D-134).
- **`POST /api/assistant/messages`** prend `{report: FactoryReportDto, history: [{question, answer}], question, model?, effort?}` et répond en `text/event-stream` :
  - **Avant le flux**, réponses HTTP en `ProblemDetail` :
    - 503 `assistant-unavailable` sans clé ;
    - 400 `invalid-request` pour un mauvais corps, un modèle non permis ou une question trop longue ;
    - 400 `conversation-too-long` ;
    - 413 au-delà de 16 Mo (`BoundedBodyAdvice`, comme le rapport).
  - **Ensuite**, des événements :
    - `text` `{delta}` ;
    - `tool` `{name, label}` ;
    - `done` `{model, usage {input, cacheRead, cacheWrite, output}, toolCalls, stop}` ;
    - `error` `{type, title, detail, retryAfter?}`, avec les types `/problems/assistant-*` de D-134.
  - L'en-tête `X-Accel-Buffering: no` est posé pour nginx.
  - La boucle tourne sur un fil virtuel. Un envoi qui échoue (client parti) arrête la boucle (D-136).
- **`FactoryReportDto` → `FactoryReport`** : nouvelle correspondance inverse dans `FactoryReportMapper`. Les noms d'items du condensé viennent du catalogue.
- Les erreurs du fournisseur ne sont **jamais** réessayées par le back (D-134).

### Docker, CI et sécurité (D-131)

- **`compose.yaml`** passe `ANTHROPIC_API_KEY`, `ANTHROPIC_MODEL` et `ANTHROPIC_EFFORT` au back, avec un défaut vide.
- **`.env.example`** reçoit les lignes commentées de ces variables, sans valeur, et l'avertissement sur `COPILOT_BIND=0.0.0.0` (le réseau peut poser des questions à vos frais).
- **nginx** reçoit `location ^~ /api/assistant/` avec `proxy_buffering off`, `proxy_read_timeout 300s` et `client_max_body_size 17m`.
- **`docker.yml`** : le test de fumée vérifie que `GET /api/assistant` répond `available: false` sans clé, à travers le front.
- **Fuites de clé** :
  - `.github/workflows/secrets.yml` lance gitleaks sur chaque PR (action épinglée par SHA) ;
  - `.githooks/pre-commit`, versionné, refuse un commit dont l'index contient `sk-ant-` ; il s'active une fois par `git config core.hooksPath .githooks`, ce que le README dira (PR 3).

## Tests (TDD)

- **`copilot-application`** :
  - `FactoryDigestTest` : chaque section, ordre du bilan, texte stable pour un même rapport ;
  - `AssistantToolsTest` :
    - schéma de la variante sans `tier`, `mamResearchIds` ni `alternateRecipeIds` ;
    - un `tier` envoyé est refusé ;
    - progression et alternatives imposées : un plan qui demande une recette non débloquée sur la fixture est impossible ;
    - message d'échec sans `mamResearchIds` ;
    - `factory_machines` : bornes, groupe inconnu ;
  - `AssistantUseCaseTest`, avec un faux `LanguageModel` scripté :
    - contrôles ;
    - boucle avec outils ;
    - 6 tours puis dernier appel sans outils ;
    - blocs `Opaque` rejoués tels quels dans le tour ;
    - historique en texte seul ;
    - erreur d'outil rendue au modèle ;
    - interruption ;
    - usage cumulé.
- **`copilot-claude`**, avec un faux serveur HTTP du JDK (`com.sun.net.httpserver`) qui rejoue des flux SSE enregistrés à la main, sans clé et sans appel réel :
  - corps de requête (cache, `tool_choice`, effort, aucun `temperature`) ;
  - texte au fil de l'eau ;
  - outil assemblé depuis `input_json_delta` ;
  - réflexion restituée à l'identique ;
  - chaque erreur du tableau ;
  - erreur en cours de flux ;
  - délai d'inactivité ;
  - clé absente des logs.
- **`copilot-app`** :
  - `AssistantControllerTest` (MockMvc, `LanguageModel` doublé) : statut avec et sans clé ; flux SSE complet ; erreurs avant le flux ; 413 ; correspondance DTO → rapport sur le rapport d'exemple ;
  - `ActuatorTest` reste vert (rien de nouveau n'est exposé).
- `./mvnw -q verify`. **Aucun test n'appelle la vraie API.**

## Documentation

- `copilot-claude/CLAUDE.md` (nouveau). Mises à jour de `copilot-application/CLAUDE.md` (paquet `assistant`), `copilot-app/CLAUDE.md` (réglages, endpoints, erreurs) et du `CLAUDE.md` racine (tableau des modules, Docker).
- `CONTEXT.md` : glossaire « Assistant » (condensé, variante d'outil).
- Nouvelle décision **D-138** si tu valides les choix ci-dessous qui ne sont pas encore écrits : `SPEND_LIMIT`, protocole d'événements, `factory_machines` limité à 50.
- Le README attend la PR 3, une fois l'assistant visible.

## À valider

1. **`alternateRecipeIds` retiré du schéma de l'assistant**, et tes alternatives possédées imposées (précision de D-130).
2. **Limite de dépense mensuelle** comme erreur à part, non réessayable : la doc de l'API la distingue du 429 ordinaire.
3. **Protocole d'événements** `text` / `tool` / `done` / `error`, et la forme des deux endpoints.
4. **Prompt système** tel que résumé ci-dessus.
5. **Hook `pre-commit` versionné** dans `.githooks/`, à activer une fois par `core.hooksPath`.

## Revues (2026-12-01)

- **Dylan Dog** : aucun critique. Corrigés : échange d'historique à texte blanc (omis, l'API refuse un texte vide) ; bornes de coût (condensé 200 000 caractères, 2 questions simultanées → 429 `assistant-busy`) ; `retry-after` plafonné à 3600 s ; entrée d'outil illisible envoyée en `{}` ; noms nettoyés dans le condensé. Notés sans correction : `not_found`/413 de l'API classés en anomalie ; `Error` dans le fil lecteur → attente du délai ; hook `pre-commit` limité aux lignes indexées ; `actions/checkout` non épinglé par SHA ; `HttpClient` jamais fermé.
- **Opus** : aucun critique, aucune régression. Corrigés : texte d'historique trop long tronqué au lieu d'être refusé ; signal d'activité (`alive`, commentaire SSE toutes les 5 s) pour voir le départ du client pendant une réflexion ; `\n\n` entre deux blocs de texte ; noms des alternatives possédées dans le condensé, « fluides en m³ », prompt (plafonds de ressources, recherches du MAM inconnues) ; `error` sur délai de l'émetteur et `usage` facultatif dans `error` ; troisième point de cache sur le dernier message ; filtrage de la progression du client déplacé dans `copilot-application`. Non fait : condensé calculé plusieurs fois par question (coût négligeable).
