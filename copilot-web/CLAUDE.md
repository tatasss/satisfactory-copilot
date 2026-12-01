# copilot-web

Client Angular de Satisfactory Copilot (D-28 à D-37). Il consomme l'API REST de [copilot-app](../copilot-app/CLAUDE.md). Les règles générales (workflow, Git, coût, langue) sont dans le [CLAUDE.md racine](../CLAUDE.md). Dossier npm à la racine du repo, **pas un module Maven**.

## Commandes (dans `copilot-web/`)

```bash
npm start                    # ng serve sur :4200, /api proxifié vers http://localhost:8080 (proxy.conf.json)
npm test -- --watch=false    # Vitest
npm run lint                 # angular-eslint
npm run build
npm run gen:api              # régénère le client ; lancé d'office avant start, build, test et lint
```

Le back-end à lancer pour le dev : voir [copilot-app](../copilot-app/CLAUDE.md) (`SATISFACTORY_DOCS_DIR` requis). Lancer tests et build en silencieux, ne montrer que les erreurs.

- Préférer les outils du MCP `angular-cli`. Avant d'écrire du code, charger `get_best_practices` et vérifier une API douteuse avec `search_documentation`.
- `vite` est épinglé sur la version exacte que demande `@angular/build` (8.3.8) : vitest utilise ce même vite au lieu d'en installer un plus récent, dont le binaire natif rolldown (1.3.4) était bloqué par Smart App Control sur ce poste. Les binaires rolldown installés (1.3.1 et 1.2.19) sont acceptés.

## Client HTTP généré (D-28, D-29)

- `src/app/api/generated/` est **généré** par `@hey-api/openapi-ts` (version épinglée) depuis `../copilot-app/openapi.json`, jamais commité, jamais édité, exclu du lint.
- **Aucun type d'API écrit à la main** : importer les types depuis `api/generated`.
- Le contrat appartient à `copilot-app` : un changement d'API se fait là-bas, puis `OpenApiContractTest -Dopenapi.write=true` régénère le fichier, puis `npm run gen:api` ici.
- Les `httpResource` générés n'envoient rien tant que leur fonction d'options renvoie `undefined` : passer `() => ({})` pour une lecture sans paramètre.
- `provideApi()` (`api/api.config.ts`) branche le client sur le `HttpClient` d'Angular ; l'URL de base est relative.

## Angular

- Composants standalone ; ne pas écrire `standalone: true` ni `changeDetection: OnPush` (défauts en v22) ; application zoneless.
- **Un dossier par composant, trois fichiers séparés `.ts` / `.html` / `.scss`** (`templateUrl`, `styleUrl`), jamais de template ni de style inline. Choix du projet, contre la préférence du guide Angular.
- Nommage v20+ : `objective-panel.ts`, classe `ObjectivePanel`, sans suffixe `.component`.
- Dossiers par fonctionnalité (D-31) : `api/`, `shell/`, `planner/` (chargé en lazy), `shared/`. Pas de `core/`, `models/` ni `features/`.
- La vue du plan (`results/plan-view`, avec Foblex et dagre) est un bloc `@defer` de `planner-page` (D-92) : ne l'importer nulle part ailleurs en direct, `web.yml` vérifie que Foblex reste dans son propre chunk. Avec le HMR de `ng serve`, Angular charge les blocs `@defer` d'office : mesurer avec `ng build` ou `ng serve --no-hmr`. Dans les tests (Playthrough par défaut), attendre `fixture.whenStable()` après le premier plan ; `DeferBlockBehavior.Manual` pour tester `@loading` et `@error`. Détail du chargement de la vue et de « Réessayer » (D-92, D-103) : [docs/web/vue-du-plan.md](../docs/web/vue-du-plan.md).
- État en signals (D-30) : `CatalogState` (`shared/catalog/`, D-85) pour le catalogue du jeu, partagé par la barre du haut et les écrans ; le service d'écran `PlannerState` pour le mode, la requête et le plan. Un composant de `shell/` ou de `shared/` n'importe jamais `planner/`, qui doit rester hors du bundle initial (règle `no-restricted-imports` d'`eslint.config.js`). `signal`, `computed`, `linkedSignal`, `input()`, `output()`, `model()`. Pas de store, pas de `BehaviorSubject`.
- Services : `@Service()` plutôt que `@Injectable({providedIn: 'root'})` ; `inject()`, jamais le constructeur.
- Formulaires : Signal Forms (`@angular/forms/signals`, D-32). `[formField]` fonctionne avec les contrôles Material (switch, chips). L'item de l'objectif (`item`) vaut l'id choisi dans l'autocomplétion (`displayWith`) ou le texte saisi (D-105) ; options et champ montrent `itemLabels` (`shared/format/`), le nom suivi de la forme quand deux items portent le même nom (D-110). Toute soumission appelle d'abord `PlannerState.dismissFieldErrors()` (D-106), et `submit()` les remet par `onInvalid` (`restoreFieldErrors()`) si une autre erreur bloque l'envoi (D-108).
- Control flow natif (`@if`, `@for` avec `track`, `@switch`), bindings `class` et `style` (ni `ngClass` ni `ngStyle`), pas de `CommonModule`.
- Pas de logique métier ni de calcul coûteux dans les templates : `computed`, pipes purs ou fonctions de `shared/format/`.
- Accessibilité : AXE et WCAG AA, libellés explicites, clavier, `role="alert"` sur les bandeaux.

## Style (D-33)

- Thème prêt à l'emploi `@angular/material/prebuilt-themes/cyan-orange.css` (sombre), sans thème SCSS sur mesure.
- Couleurs : **seulement les jetons `--mat-sys-*`**, jamais une couleur en dur. Nombres en `var(--app-font-mono)` (Roboto Mono).
- Polices et icônes embarquées dans le build (D-66) : `@fontsource/roboto`, `@fontsource/roboto-mono` et `material-symbols` (outlined), déclarés dans `styles` d'`angular.json`. **Jamais de Google Fonts** : le client doit marcher hors ligne, et `web.yml` échoue si `dist/` cite `fonts.googleapis.com` ou `fonts.gstatic.com`. Une nouvelle graisse se déclare de la même façon.

## MAXIMISE et plafonds (D-76 à D-84)

Règles détaillées dans [docs/web/maximise.md](../docs/web/maximise.md) : à lire avant de toucher à MAXIMISE ou aux plafonds.

## Sauvegarde (D-114 à D-122)

Ce que contient le `.sav` (classes de machines, recette, productivité, inventaires, ressource des extracteurs, puissance) : [docs/web/sauvegarde.md](../docs/web/sauvegarde.md), à lire avant de toucher à l'extracteur du relevé (`shared/savegame/`).

L'écran « Mon usine » (`factory/`, route `/usine`, D-115 à D-125) : [docs/web/tableau-de-bord.md](../docs/web/tableau-de-bord.md), à lire avant de toucher à `factory-page`, `save-drop`, `balance-table`, `underused-list`, `power-summary`, `ignored-summary` ou aux liens de la barre du haut.

L'assistant de « Mon usine » (`factory/assistant/`, `factory/assistant-panel/`, `shared/markdown/`, D-126 à D-138) : [docs/web/assistant.md](../docs/web/assistant.md), à lire avant d'y toucher.

## Recherches du MAM (D-99 à D-101)

Règles détaillées dans [docs/web/mam.md](../docs/web/mam.md) : à lire avant de toucher aux recherches du MAM.

## Vue Graphe (D-38 à D-48)

Règles détaillées dans [docs/web/graphe.md](../docs/web/graphe.md) : à lire avant de toucher à la vue Graphe, à `scrollbar-gutter` de `styles.scss` (D-89) ou aux doublures de `src/test-setup.ts`.

## Erreurs (D-36)

ProblemDetail `/problems/<code>` : 400 `invalid-request` → erreurs sur les champs ; 400 `unknown-reference` → bandeau ; 422 `infeasible-plan` → bandeau, et plan partiel affiché comme un plan s'il existe ; 422 `unbounded-plan` → bandeau « Production illimitée » et « Passer en débit fixe » ; 500 ou réseau → « Le serveur ne répond pas. » et « Réessayer ». Le `detail` est déjà en français : on l'affiche tel quel.

## Tests

- Vitest + TestBed ; harnesses d'Angular Material pour piloter les contrôles ; `provideHttpClientTesting` pour HTTP, jamais un vrai back-end. Noms des tests en français, qui décrivent le comportement.
- TypeScript `strict` et `strictTemplates`, pas de `any`.

## Image Docker (D-57)

**Une route ne doit pas finir par un segment contenant un point** : nginx la prendrait pour un fichier et répondrait 404. Le reste (nginx, cache, relais vers `back`) est dans [docs/web/docker.md](../docs/web/docker.md) : à lire avant de toucher à nginx ou à l'image du front.

## CI (D-37)

`.github/workflows/web.yml` (Node 24 : `npm ci`, lint, test, build), déclenché par `copilot-web/**` et `copilot-app/openapi.json` ; `maven.yml` ignore `copilot-web/**`. Les deux étant filtrés par chemins, **aucun ne doit être un check obligatoire** de la protection de branche : une PR qui ne les déclenche pas resterait bloquée.
