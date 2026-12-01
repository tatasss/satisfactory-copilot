# copilot-web — Assistant de « Mon usine » (D-126 à D-138)

Règles de `copilot-web` propres au chat de l'assistant (`src/app/factory/assistant/`, `factory/assistant-panel/`, `shared/markdown/`), à lire avant d'y toucher. Les règles du module sont dans [copilot-web/CLAUDE.md](../../copilot-web/CLAUDE.md) ; l'écran qui l'héberge est décrit dans [tableau-de-bord.md](tableau-de-bord.md) ; le back (`GET /api/assistant`, `POST /api/assistant/messages`) dans [copilot-app/CLAUDE.md](../../copilot-app/CLAUDE.md).

## Panneau

Le chat est le premier panneau de l'accordéon de `/usine` (D-126). Il ne fait aucun appel au modèle avant la première question.

- **Résumé replié** (D-136) : « Posez une question sur votre usine » (conversation vide), « 3 échanges · Sonnet 5.5 » (en cours), « Réponse en cours… » pendant une réponse, « Indisponible : aucune clé API » sans clé. Replier le panneau n'interrompt pas la réponse.
- **Barre** : sélecteurs « Modèle » et « Effort » (`mat-select`, listes données par le statut) et bouton « Nouvelle conversation », actif s'il y a au moins un échange.
- **Fil** : il défile. Chaque échange montre la question, puis la réponse en markdown, avec une ligne d'état sous le texte pendant la réponse (« Calcul d'un plan… »). Il descend tout seul pendant la réponse, sauf si l'utilisateur est remonté lire plus haut.
- **Ligne de coût** (D-132) : sous la réponse, en police mono et discrète : modèle, nombre d'outils appelés, tokens « entrée · lus dans le cache · écrits dans le cache · sortie ». Pas de prix en euros (il faudrait tenir une table de tarifs). Une réponse interrompue ou en erreur montre ce qui a été consommé, s'il y en a (`usage` de l'événement `error`).
- **Fin de réponse** (D-134) : `MAX_TOKENS` marque « réponse coupée » ; `REFUSAL` affiche « L'assistant n'a pas pu répondre à cette question. ».
- **Saisie** : un `textarea` où Entrée envoie et Maj+Entrée va à la ligne, un compteur « 0 / 2000 » (la limite vient du statut), puis « Envoyer ». Pendant une réponse, le bouton devient « Arrêter » : il coupe le flux (`AbortController`), le texte reçu reste, marqué « réponse interrompue » (D-136).
- **Limite d'échanges** : quand l'historique atteint `maxExchanges`, la saisie est désactivée et le fil propose « Nouvelle conversation », sans appeler le back.

## Sans clé et statut injoignable

- **Sans clé** (`available` faux) : le panneau s'ouvre, mais au lieu du chat il explique `ANTHROPIC_API_KEY`, renvoie au README et rappelle que le bilan reste utilisable.
- **Statut injoignable** (`GET /api/assistant` en échec) : un bandeau « Le serveur ne répond pas. » avec « Réessayer », dans le panneau.

## Erreurs

- **Avant le flux** (réponse HTTP en `ProblemDetail`, D-36) :
  - 400 `invalid-request` : le `detail` et les erreurs de champ ;
  - 400 `conversation-too-long` : « Conversation trop longue. » et « Nouvelle conversation » ;
  - 413 : le `detail` ;
  - 429 `assistant-busy` : le `detail` et « Réessayer » ;
  - 503 `assistant-unavailable` : le statut est relu et le panneau passe en mode « sans clé » ;
  - réseau ou 5xx : « Le serveur ne répond pas. » et « Réessayer ».
- **Pendant le flux** (événement `error`) : le texte reçu reste, marqué « réponse interrompue », puis le `detail` ; « Réessayer » seulement si `retryable`, avec « (dans N s) » quand `retryAfter` est connu.
- **Fin sans `done` ni `error`** (coupure, délai) : réponse interrompue, « Le service ne répond pas. », « Réessayer ».
- **« Réessayer »** repose la même question avec l'historique d'avant. L'échange en erreur est remplacé, pas dupliqué. Aucun nouvel essai automatique : rien n'est payé deux fois sans que l'utilisateur le sache (D-134).

## AssistantState

Service d'écran (`factory/assistant/`), fourni par `factory-page` comme `SaveState`.

- **Signals** : le statut (`httpResource` généré sur `GET /api/assistant`), les échanges (question, réponse, état `streaming` / `done` / `interrupted` / `error`, outil en cours, usage, modèle, nombre d'outils, arrêt, problème), le modèle et l'effort choisis. Méthodes : `ask`, `stop`, `retry`, `reset`.
- **Mémoire seule** : la conversation n'est dans aucun stockage, ni `sessionStorage` ni `localStorage`, comme la sauvegarde (D-120).
- **Préférences** : seuls le modèle et l'effort sont gardés dans `localStorage` (D-132). Chaque lecture et chaque écriture est dans un `try/catch` (stockage absent ou plein) ; une valeur absente de la liste du statut revient au défaut.
- **Historique envoyé** (D-133) : les échanges terminés, en texte seul (question et réponse), sans outils ni usage. La réponse d'un échange interrompu est envoyée telle quelle ; le back omet les textes vides.
- **Nouveau rapport ou « Retirer la sauvegarde »** : la conversation est effacée et une réponse en cours est arrêtée. Si elle n'était pas vide, une ligne « Nouvelle sauvegarde : la conversation précédente a été effacée. » s'affiche (D-136).

## AssistantStream

`factory/assistant/assistant-stream.ts` lit le flux du `POST /api/assistant/messages`.

- **`fetch` et non `HttpClient`** (D-135) : il faut un `POST` avec corps et les octets au fil de l'eau (`ReadableStream`). C'est l'exception à la règle « `HttpClient` partout ». `fetch` est injecté par le jeton `ASSISTANT_FETCH` (`globalThis.fetch` par défaut), doublé dans les tests comme `SAVE_READER_WORKER_FACTORY`.
- **Découpe SSE** : lignes `event:` et `data:`, blocs séparés par une ligne vide, `\r\n` toléré, un événement peut être coupé entre deux paquets.
- **Commentaires** : une ligne qui commence par `:` est un signal d'activité du back (réflexion longue) ; elle est ignorée.
- **Événements** : `text`, `tool`, `done`, `error`. Leurs types, comme ceux des problèmes, viennent du client généré (`AssistantTextEvent`…), jamais écrits à la main.
- **Fin sans `done` ni `error`** : le flux se termine comme une réponse interrompue (voir « Erreurs »).
- **Avant le flux** : une réponse HTTP qui n'est pas un flux est lue comme un `ProblemDetail`.

## Markdown

`shared/markdown/`, importé seulement par `factory/` : `marked` n'est chargé qu'avec l'écran lazy.

- **`marked`** à version exacte épinglée.
- **HTML échappé** : le HTML écrit par le modèle n'est jamais rendu (D-135).
- **Liens** : seulement `http` et `https` ; pas de `javascript:`.
- **Rendu** : `[innerHTML]`, assaini par Angular. Un pipe pur rend le texte au fil de l'eau ; seul le texte de l'échange en cours change.
- **Tableaux** : enveloppés dans un conteneur défilant et focalisable au clavier, comme les autres tableaux de l'appli.
- **Pas de multimédia** : ni Mermaid ni SVG du modèle.

## Tests

Vitest, TestBed et harnesses Material, aucun vrai back. `fetch` est doublé par `ASSISTANT_FETCH`. La mise en page et le vrai flux (dont le relais de `ng serve`, qui ne doit pas mettre le flux en tampon) se vérifient à la main dans le navigateur.
