# copilot-web — Assistant de « Mon usine » (D-126 à D-138)

Règles de `copilot-web` propres au chat de l'assistant (`src/app/factory/assistant/`, `factory/assistant-panel/`, `shared/markdown/`), à lire avant d'y toucher. Les règles du module sont dans [copilot-web/CLAUDE.md](../../copilot-web/CLAUDE.md) ; l'écran qui l'héberge est décrit dans [tableau-de-bord.md](tableau-de-bord.md) ; le back (`GET /api/assistant`, `POST /api/assistant/messages`) dans [copilot-app/CLAUDE.md](../../copilot-app/CLAUDE.md).

## Panneau

Le chat est le premier panneau de l'accordéon de `/usine` (D-126). Il ne fait aucun appel au modèle avant la première question.

- **Composant** : `AssistantPanel` (`factory/assistant-panel/`), qui n'a pas d'entrée : il injecte `AssistantState` et ne fait qu'afficher ses signals (`status`, `available`, `statusFailed`, `exchanges`, `notice`, `streaming`, `limitReached`, `canAsk`, `canRetry`, `model`, `effort`, `maxQuestionLength`) et relayer `ask`, `stop`, `retry`, `reset`, `setModel`, `setEffort`, `reloadStatus`. `factory-page` le met dans le premier panneau (`<app-assistant-panel class="assistant" />`), le résumé replié est `AssistantState.summary()`. Tests : `AssistantState` est doublé par `fakeAssistantState()` (`factory/test-helpers.ts`, des signals que le test pose, `ask` accepte par défaut).
- **Résumé replié** (D-136) : « Posez une question sur votre usine » (conversation vide), « 3 échanges · Sonnet 5.5 » (en cours), « Réponse en cours… » pendant une réponse, « Indisponible : aucune clé API » sans clé. Replier le panneau n'interrompt pas la réponse.
- **Barre** : sélecteurs « Modèle » (noms du statut) et « Effort » (`mat-select`, listes données par le statut ; libellés français `low` « Bas », `medium` « Moyen », `high` « Élevé », `xhigh` « Très élevé », `max` « Maximal », l'id pour un niveau inconnu) branchés sur `setModel` et `setEffort`, et bouton « Nouvelle conversation », actif s'il y a au moins un échange. La ligne d'information (`notice()`) est dessous, discrète.
- **Fil** (`.thread`, `role="log"`, focalisable) : il défile. Chaque échange (`track` sur l'id) montre la question, puis la réponse en markdown (`[innerHTML]="exchange.answer | markdown"`), avec une ligne d'état sous le texte pendant la réponse (l'outil en cours, « Calcul d'un plan… », ou « Réflexion… » tant que rien n'est arrivé). Il descend tout seul pendant la réponse (`afterRenderEffect`), sauf si l'utilisateur est remonté lire plus haut : un `scroll` calcule la distance au bas, et le fil ne suit que si elle est de 40 px au plus (`PINNED_THRESHOLD`). Poser une question, ou « Réessayer », le recale en bas.
- **Accessibilité du fil** : `aria-live="off"` explicite malgré `role="log"` (qui est une région vivante polie par défaut) : la réponse arrive par petits morceaux, un lecteur d'écran relirait tout le flux à chacun. Une région `role="status"` masquée (`announcement`) annonce seulement la fin : « Réponse terminée. », « Réponse interrompue. » ou le message du problème. Elle n'annonce pas le texte de la réponse (du markdown brut serait lu avec ses symboles, et le doublon gênerait la navigation) : on le lit en parcourant le fil.
- **Ligne de coût** (D-132, `formatCostLine`, `assistant-panel/cost-line.ts`) : sous la réponse, en police mono et discrète : modèle, « N outil(s) » (omis à zéro), tokens « entrée X · cache lu Y · cache écrit Z · sortie W tokens » (nombres `formatNumber`, fr-FR). Pas de prix en euros (il faudrait tenir une table de tarifs). Une réponse interrompue ou en erreur montre ce qui a été consommé, s'il y en a (`usage` de l'événement `error`) ; rien à dire, pas de ligne.
- **Fin de réponse** (D-134) : `MAX_TOKENS` marque « Réponse coupée » ; `REFUSAL` affiche « L'assistant n'a pas pu répondre à cette question. » (une marque, pas un bandeau d'erreur).
- **Saisie** : un `textarea` (Signal Forms : `form`, `maxLength` du statut, `disabled` à la limite d'échanges ; autosize de 1 à 6 lignes) où Entrée envoie et Maj+Entrée va à la ligne (une validation de composition IME n'envoie rien), un compteur « 0 / 2000 » en mono (la limite vient du statut ; `maxLength` pose aussi l'attribut `maxlength`, `[attr.maxlength]` étant refusé sur un `[formField]`), puis « Envoyer » (désactivé si `!canAsk()` ou saisie vide). La saisie n'est vidée que si `ask()` rend `true`. Le focus revient dans la saisie après un envoi, « Arrêter » ou « Nouvelle conversation ». Pendant une réponse, le bouton devient « Arrêter » : il coupe le flux (`AbortController`), le texte reçu reste, marqué « Réponse interrompue » (D-136).
- **Limite d'échanges** : quand l'historique atteint `maxExchanges`, la saisie est désactivée et le fil affiche « Limite de N échanges atteinte. » avec « Nouvelle conversation », sans appeler le back.

## Sans clé et statut injoignable

- **Sans clé** (`available` faux) : le panneau s'ouvre, mais au lieu du chat il explique `ANTHROPIC_API_KEY` (fichier `.env` ou variable d'environnement, redémarrage du back), renvoie au README et rappelle que le bilan reste utilisable.
- **Statut injoignable** (`statusFailed`) : un bandeau « Le serveur ne répond pas. » avec « Réessayer » (`reloadStatus()`), dans le panneau. Tant que le statut n'est pas lu, une barre de progression remplace le chat.
- **Erreurs d'un échange** : un `app-problem-banner` (`role="alert"`) sous la réponse, avec le message (le `detail` du back contient déjà le délai : « Réessayez dans 30 s. », rien n'est ajouté), les erreurs de champ (« champ : message ») et « Nouvelle conversation » pour `conversation-too-long`. « Réessayer » seulement sur le dernier échange et si `canRetry()`.

## Erreurs

- **Avant le flux** (réponse HTTP en `ProblemDetail`, D-36) :
  - 400 `invalid-request` : le `detail` et les erreurs de champ ;
  - 400 `conversation-too-long` : « Conversation trop longue. » et « Nouvelle conversation » ;
  - 413 : le `detail` ;
  - 429 `assistant-busy` : le `detail` et « Réessayer » ;
  - 503 `assistant-unavailable` : le statut est relu et le panneau passe en mode « sans clé » ;
  - réseau ou 5xx : « Le serveur ne répond pas. » et « Réessayer ».
- **Pendant le flux** (événement `error`) : le texte reçu reste, marqué « réponse interrompue », puis le `detail` ; « Réessayer » seulement si `retryable`, sans suffixe de délai (le `detail` le porte).
- **Fin sans `done` ni `error`** (coupure, délai) : réponse interrompue, « Le service ne répond pas. », « Réessayer ».
- **« Réessayer »** repose la même question avec l'historique d'avant. L'échange en erreur est remplacé, pas dupliqué. Aucun nouvel essai automatique : rien n'est payé deux fois sans que l'utilisateur le sache (D-134).

## AssistantState

Service racine (`factory/assistant/`), comme `SaveState` : la conversation survit au changement de page. À la destruction de `factory-page` (on quitte `/usine`), une réponse en cours est arrêtée (`stop()`) ; à chaque création de `factory-page`, le statut est relu (`reloadStatus()`), pour sortir du mode « sans clé » après l'ajout d'une clé sans recharger la page.

- **Signals** : le statut (`httpResource` généré sur `GET /api/assistant`), les échanges (question, réponse, état `streaming` / `done` / `interrupted` / `error`, outil en cours, usage, modèle, nombre d'outils, arrêt, problème), le modèle et l'effort choisis. Méthodes : `ask`, `stop`, `retry`, `reset`.
- **Mémoire seule** : la conversation n'est dans aucun stockage, ni `sessionStorage` ni `localStorage`, comme la sauvegarde (D-120).
- **Préférences** : seuls le modèle et l'effort sont gardés dans `localStorage` (D-132). Chaque lecture et chaque écriture est dans un `try/catch` (stockage absent ou plein) ; une valeur absente de la liste du statut revient au défaut.
- **Historique envoyé** (D-133) : les échanges terminés, en texte seul (question et réponse), sans outils ni usage. La réponse d'un échange interrompu est envoyée telle quelle ; le back omet les textes vides.
- **Nouveau rapport ou « Retirer la sauvegarde »** : la conversation est effacée et une réponse en cours est arrêtée. Si elle n'était pas vide, une ligne « Nouvelle sauvegarde : la conversation précédente a été effacée. » s'affiche (D-136) ; elle survit au passage par la lecture du rapport suivant et ne s'efface qu'à la prochaine question, au réessai ou à « Nouvelle conversation ».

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
- **Tableaux** : enveloppés dans un conteneur défilant et focalisable au clavier (`.md-table`), comme les autres tableaux de l'appli. Le markdown étant inséré par `[innerHTML]`, l'encapsulation ne l'atteint pas : ses styles (`.md-table`, code, listes, citations) sont en `::ng-deep` limité au fil (`.thread ::ng-deep`), en jetons `--mat-sys-*`. Les blocs de code passent à la ligne au lieu de défiler (pas une zone défilante de plus à atteindre au clavier).
- **Pas de multimédia** : ni Mermaid ni SVG du modèle.

## Tests

Vitest, TestBed et harnesses Material (`MatSelectHarness`), aucun vrai back. `fetch` est doublé par `ASSISTANT_FETCH`. Sous jsdom, le défilement se teste en posant `scrollHeight`, `clientHeight` et `scrollTop` du fil. La feuille de style du panneau est tout juste sous le budget `anyComponentStyle` de 4 kB (avertissement au-delà) : y ajouter du CSS demande d'en retirer. La mise en page et le vrai flux (dont le relais de `ng serve`, qui ne doit pas mettre le flux en tampon) se vérifient à la main dans le navigateur.
