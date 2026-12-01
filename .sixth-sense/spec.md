# Spec — Front de l'assistant de « Mon usine » (feat/assistant-front)

- Statut : **validée le 2026-12-01** (les quatre points)
- Depuis `master` @ `648daa6` (PR #53 mergée : back de l'assistant). PR 3 sur 3 (D-137).
- **Fonctionnalité** : `copilot-web` (écran `/usine`), README, doc. Revues Dylan Dog puis Opus à la fin.
- Décisions : D-126, D-132 à D-136 et D-138 pour l'écran.

## Objectif

Le chat « Assistant » devient le premier panneau de l'accordéon de « Mon usine ». Il parle au back de la PR 2 : `GET /api/assistant` pour le statut, `POST /api/assistant/messages` pour la réponse en flux.

## Écran

- **Accordéon** : quatre panneaux, dans cet ordre : « Assistant », « Bilan par item », « Machines arrêtées ou sous-utilisées », « Électricité ». **À l'arrivée d'un rapport, aucun n'est ouvert** (D-126). Le `linkedSignal` `open` revient à `null`, au lieu de `balance`, et la ligne « Ouvrez une section… » s'affiche. Les mécanismes de hauteur sont inchangés : le panneau ouvert prend la place restante, les autres sont réduits à leur en-tête. Le seuil bas `@container` passe de 3 à 4 en-têtes.
- **Résumé de l'en-tête replié** (D-136) :
  - « Posez une question sur votre usine » quand la conversation est vide ;
  - « 3 échanges · Sonnet 5.5 » quand elle est en cours ;
  - « Réponse en cours… » pendant une réponse ;
  - « Indisponible : aucune clé API » sans clé.

  Replier le panneau n'interrompt pas la réponse.
- **Panneau ouvert** (`factory/assistant-panel/`), de haut en bas :
  1. **Barre** : sélecteurs « Modèle » et « Effort » (`mat-select`, listes données par le statut), et bouton « Nouvelle conversation », actif s'il y a au moins un échange.
  2. **Fil** : il défile, et chaque échange s'y affiche ainsi :
     - **la question** ;
     - **la réponse** en markdown ; pendant la réponse, une ligne d'état sous le texte (« Calcul d'un plan… »…) ;
     - **sous la réponse**, en police mono, discret : modèle, nombre d'outils appelés, tokens « entrée · lus dans le cache · écrits dans le cache · sortie » (D-132). Pour une réponse interrompue ou en erreur, ce qui a été consommé, s'il y en a (`usage` de l'événement `error`) ;
     - **une réponse coupée** (`MAX_TOKENS`) est marquée « réponse coupée », **une réponse refusée** (`REFUSAL`) affiche « L'assistant n'a pas pu répondre à cette question. » (D-134).

     Le fil descend tout seul pendant la réponse, sauf si l'utilisateur est remonté lire plus haut.
  3. **Saisie** : un `textarea` (Entrée envoie, Maj+Entrée va à la ligne) et un compteur « 0 / 2000 », puis le bouton « Envoyer ». Pendant une réponse, le bouton devient « Arrêter ».
- **Sans clé** : le panneau s'ouvre, mais au lieu du chat il explique `ANTHROPIC_API_KEY`, renvoie au README, et rappelle que le bilan reste utilisable.
- **Statut injoignable** (`GET` en échec) : un bandeau « Le serveur ne répond pas. » avec « Réessayer », dans le panneau.

## Erreurs dans le fil (D-134, D-138)

- **Avant le flux** (réponse HTTP en `ProblemDetail`) :
  - 400 `invalid-request` : le `detail` et les erreurs de champ ;
  - 400 `conversation-too-long` : « Conversation trop longue. » et « Nouvelle conversation » ;
  - 413 : le `detail` ;
  - 429 `assistant-busy` : le `detail` et « Réessayer » ;
  - 503 `assistant-unavailable` : le statut est relu et le panneau passe en mode « sans clé » ;
  - réseau ou 5xx : « Le serveur ne répond pas. » et « Réessayer ».
- **Pendant le flux** (événement `error`) : le texte reçu reste, marqué « réponse interrompue », puis le `detail` et « Réessayer » si `retryable`, avec « (dans N s) » quand `retryAfter` est connu.
- **Fin du flux sans `done` ni `error`** (coupure, délai) : réponse interrompue, « Le service ne répond pas. », « Réessayer ».
- **« Réessayer »** repose la même question avec l'historique d'avant. L'échange en erreur est remplacé, pas dupliqué.
- **« Arrêter »** coupe le flux (`AbortController`). Le texte reçu reste, marqué « réponse interrompue » (D-136).

## État et flux

- **`AssistantState`** (`factory/assistant/`, service d'écran fourni par `factory-page`, comme `SaveState`) :
  - **signals** : statut (`httpResource` généré sur `GET /api/assistant`), `exchanges` (question, réponse, état `streaming` / `done` / `interrupted` / `error`, outil en cours, usage, modèle, nombre d'outils, arrêt, problème), `model`, `effort` ;
  - **méthodes** : `ask(question)`, `stop()`, `retry()`, `reset()` ;
  - **préférences** : `model` et `effort` sont gardés dans `localStorage` (D-132). Chaque lecture et écriture est dans un `try/catch`, et une valeur absente de la liste du statut revient au défaut ;
  - **historique envoyé** : les échanges terminés, en texte seul (D-133). La réponse d'un échange interrompu est envoyée telle quelle, et le back omet les textes vides ;
  - **nouveau rapport ou « Retirer la sauvegarde »** : la conversation est effacée et une réponse en cours est arrêtée. Si la conversation n'était pas vide, une ligne « Nouvelle sauvegarde : la conversation précédente a été effacée. » s'affiche (D-136) ;
  - **limite d'échanges** : quand l'historique atteint `maxExchanges`, la saisie est désactivée et le fil propose « Nouvelle conversation » sans appeler le back ;
  - **mémoire seule** : rien n'est gardé dans `sessionStorage`, comme la sauvegarde (D-120).
- **`AssistantStream`** (`factory/assistant/assistant-stream.ts`) :
  - lecture du flux par `fetch` et `ReadableStream`, et non par `HttpClient` : il faut un `POST` avec corps et les octets au fil de l'eau (D-135). `fetch` est injecté par un jeton (`ASSISTANT_FETCH`, `globalThis.fetch` par défaut), doublé dans les tests comme `SAVE_READER_WORKER_FACTORY` ;
  - lecture SSE : lignes `event:` et `data:`, blocs séparés par une ligne vide, commentaires `:` ignorés (signal d'activité), `\r\n` toléré ;
  - les types des événements et des problèmes viennent du client généré (`AssistantTextEvent`…), jamais écrits à la main.
- **Markdown** (`shared/markdown/`) :
  - `marked` (version exacte épinglée) ; le HTML écrit par le modèle est échappé, jamais rendu (D-135) ;
  - le rendu passe par `[innerHTML]`, assaini par Angular ;
  - un tableau est enveloppé dans un conteneur défilant, focalisable au clavier, comme les tableaux de l'appli (à vérifier : l'assainisseur doit garder `tabindex`, sinon le conteneur est posé autrement) ;
  - un pipe pur rend le texte au fil de l'eau ; seul le texte de l'échange en cours change ;
  - `marked` n'est importé que par `factory/`, donc chargé avec l'écran lazy.

## Développement

- **`proxy.conf.json`** : le relais de `ng serve` doit laisser passer le flux sans tampon. À vérifier dans le navigateur, et à corriger s'il le met en tampon.

## Tests (Vitest, TestBed, harnesses Material, aucun vrai back)

- **`assistant-stream.spec.ts`** :
  - découpe SSE, y compris un événement coupé entre deux paquets, les commentaires et `\r\n` ;
  - chaque type d'événement ;
  - `ProblemDetail` avant le flux ;
  - fin sans `done` ;
  - arrêt par `AbortController`.
- **`assistant-state.spec.ts`** :
  - `ask` ajoute un échange, accumule le texte, l'outil en cours et l'usage ;
  - historique envoyé en texte seul ;
  - limite d'échanges ;
  - `retry` remplace l'échange ;
  - `stop` ;
  - effacement sur nouveau rapport, avec la ligne d'information ;
  - préférences (`localStorage` absent, valeur hors liste) ;
  - 503 qui relit le statut.
- **`assistant-panel.spec.ts`** :
  - mode sans clé ;
  - sélecteurs ;
  - Entrée et Maj+Entrée ;
  - compteur et limite ;
  - « Arrêter » ;
  - rendu markdown avec un tableau ;
  - « réponse coupée », « réponse interrompue », refus ;
  - ligne de coût ;
  - « Réessayer » ;
  - « Nouvelle conversation ».
- **`markdown.spec.ts`** : HTML échappé, tableau enveloppé, lien sans `javascript:`.
- **`factory-page.spec.ts`** : quatre panneaux dans l'ordre, aucun ouvert à l'arrivée d'un rapport (remplace le test « bilan ouvert »), et les résumés de l'assistant.
- **`npm run lint`, `npm test`, `npm run build`** ; `web.yml` vérifie déjà la taille des chunks, et `marked` doit rester dans le chunk de `factory/`.
- **Navigateur**, avec le back de dev et une clé : mise en page à 1280×800, 1366×768 et 360 px (aucun défilement de la fenêtre, fil qui défile, saisie visible), flux réel, « Arrêter », erreurs, mode sans clé. Le seul coût est le banc d'essai ci-dessous.

## Banc d'essai (D-132), avec ton accord explicite

Une dizaine de vraies questions sur ta partie, posées à Sonnet 5.5 puis à Haiku 5.5, sur ta clé. Coût estimé : quelques centimes. Je relève pour chaque réponse : justesse des chiffres (comparés au bilan), appels d'outils, coût en tokens. J'écris le résultat dans `docs/assistant-banc-essai.md` et je propose un défaut. Le changer serait une révision de D-132.

## Documentation

- **README** :
  - présentation de l'assistant à côté de « Mon usine », sans capture si possible ;
  - **configuration** : `ANTHROPIC_API_KEY` dans `.env`, clé dédiée avec limite de dépense, révocation en cas de fuite ;
  - modèle et effort ;
  - activation du hook `git config core.hooksPath .githooks` ;
  - schéma d'architecture avec `copilot-claude` et le catalogue d'outils partagé.
- **`docs/web/assistant.md`** (nouveau) : règles de l'écran. Un renvoi d'une ligne depuis `copilot-web/CLAUDE.md`.
- **`docs/web/tableau-de-bord.md`** : accordéon à quatre panneaux, aucun ouvert à l'arrivée, nouveau seuil bas.
- **Points ouverts** : ceux que la PR laisse, s'il y en a.

## À valider

1. **`fetch` injectable** pour le flux, au lieu de `HttpClient` : D-135 l'avait prévu, et le projet impose `HttpClient` partout ailleurs.
2. **Panneau ouvrable sans clé**, avec l'explication, au lieu d'un panneau désactivé qu'on ne peut pas lire.
3. **Ligne de coût** : en tokens seulement, sans prix en euros. Un prix demanderait de tenir une table de tarifs à jour.
4. **Banc d'essai** sur ta clé, après la PR et avant le merge, avec ton accord le moment venu.

## Revues (2026-12-01)

- **Dylan Dog** : aucun critique ; markdown éprouvé sur 25 charges XSS. Corrigés : notice « Nouvelle sauvegarde » perdue en passant par `reading` ; réponse arrêtée et statut relu avec `factory-page` (service racine gardé, comme `SaveState`) ; Entrée pendant une composition IME ; limite comptée sur les seuls échanges envoyés ; « Réponse coupée » annoncée. Notés sans correction : réponse re-rendue en entier à chaque morceau (sélection perdue pendant le flux) ; focus perdu à la dernière question permise ; `GET /api/assistant` en double à la première visite.
- **Opus** : aucun critique, contrat avec le back respecté. Corrigés : seuil bas recalculé (478 px, bilan à 2 lignes au minimum) pour ne pas basculer en repli à 1280×800 et 1366×768, assistant en repli à la hauteur de la zone ; délai « (dans N s) » en double ; `docker compose up -d back` pour relire `.env` ; README (renvoi, flèche `copilot-claude → copilot-application`) ; `shared/markdown` interdit dans `shell/` ; modèle du résumé = celui qui a répondu ; « coût inconnu (réponse arrêtée) » ; pas de double annonce d'une erreur. Notés sans correction : panneau replié au retour du planificateur (conforme à D-126) ; notice visible seulement panneau ouvert ; budget de style 4 kB proche.
