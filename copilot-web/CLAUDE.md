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
- La vue du plan (`results/plan-view`, avec Foblex et dagre) est un bloc `@defer` de `planner-page` (D-92) : ne l'importer nulle part ailleurs en direct, `web.yml` vérifie que Foblex reste dans son propre chunk. Avec le HMR de `ng serve`, Angular charge les blocs `@defer` d'office : mesurer avec `ng build` ou `ng serve --no-hmr`. Dans les tests (Playthrough par défaut), attendre `fixture.whenStable()` après le premier plan ; `DeferBlockBehavior.Manual` pour tester `@loading` et `@error`. « Réessayer » du `@error` (D-103) passe le formulaire par `sessionStorage` (`planner-page/pending-plan.ts`, `ObjectivePanel.snapshot()` et `restore()`) ; la directive `ViewFailedMark` du bandeau met `PlannerState.viewFailed`. `web.yml` repère dagre par `acyclicer` : ses options `nodesep` et `rankdir` sont aussi écrites par `plan-layout.ts`.
- État en signals (D-30) : `CatalogState` (`shared/catalog/`, D-85) pour le catalogue du jeu, partagé par la barre du haut et les écrans ; le service d'écran `PlannerState` pour le mode, la requête et le plan. Un composant de `shell/` ou de `shared/` n'importe jamais `planner/`, qui doit rester hors du bundle initial (règle `no-restricted-imports` d'`eslint.config.js`). `signal`, `computed`, `linkedSignal`, `input()`, `output()`, `model()`. Pas de store, pas de `BehaviorSubject`.
- Services : `@Service()` plutôt que `@Injectable({providedIn: 'root'})` ; `inject()`, jamais le constructeur.
- Formulaires : Signal Forms (`@angular/forms/signals`, D-32). `[formField]` fonctionne avec les contrôles Material (switch, chips). L'item de l'objectif (`item`) vaut l'id choisi dans l'autocomplétion (`displayWith`) ou le texte saisi (D-105). Toute soumission appelle d'abord `PlannerState.dismissFieldErrors()` (D-106).
- Control flow natif (`@if`, `@for` avec `track`, `@switch`), bindings `class` et `style` (ni `ngClass` ni `ngStyle`), pas de `CommonModule`.
- Pas de logique métier ni de calcul coûteux dans les templates : `computed`, pipes purs ou fonctions de `shared/format/`.
- Accessibilité : AXE et WCAG AA, libellés explicites, clavier, `role="alert"` sur les bandeaux.

## Style (D-33)

- Thème prêt à l'emploi `@angular/material/prebuilt-themes/cyan-orange.css` (sombre), sans thème SCSS sur mesure.
- Couleurs : **seulement les jetons `--mat-sys-*`**, jamais une couleur en dur. Nombres en `var(--app-font-mono)` (Roboto Mono).
- Polices et icônes embarquées dans le build (D-66) : `@fontsource/roboto`, `@fontsource/roboto-mono` et `material-symbols` (outlined), déclarés dans `styles` d'`angular.json`. **Jamais de Google Fonts** : le client doit marcher hors ligne, et `web.yml` échoue si `dist/` cite `fonts.googleapis.com` ou `fonts.gstatic.com`. Une nouvelle graisse se déclare de la même façon.

## MAXIMISE et plafonds (D-76 à D-84)

- Le mode (`FIXED` / `MAXIMISE`) vit dans `PlannerState.mode` et part dans chaque requête. `ObjectivePanel.changeMode()` le change et, si un plan a déjà été demandé, soumet le **formulaire actuel** (D-81) : invalide, il montre ses erreurs sans calculer. « Passer en débit fixe » passe par la même méthode (`viewChild` de la page). « Réinitialiser » remet `FIXED`.
- En Maximiser, le champ de l'objectif est masqué, sa validation est coupée, et la proportion envoyée vaut 1 (D-80). Le débit saisi est gardé pour le retour en Débit fixe.
- `PlannerState.calculate()` ne garde que les plafonds remplis (débit fini) et omet `resourceLimits` quand il n'en reste aucun. Les lignes de « Mes ressources » (`GET /api/resources`, lu par `CatalogState`) sont dans le modèle du formulaire, un champ vide valant NaN. Elles s'affichent dans le composant `resource-limits` (D-84), mais leurs validations restent dans le formulaire du panneau.
- L'erreur serveur `resourceLimits[i].ratePerMinute` suit la position dans la requête **envoyée** (seuls les plafonds remplis), pas la ligne affichée : `limitServerError` retrouve la ligne par `itemId`. La section se déplie d'office à chaque réponse qui refuse un plafond (la source du `linkedSignal` est l'objet `fieldErrors`, nouveau à chaque réponse). `fieldErrors` est vide pendant un calcul : ses indices suivent la requête précédente.
- `summary-cards` montre la carte « Débit maximal » (débit obtenu et goulots) quand `plan.mode === 'MAXIMISE'` (D-80). Le titre d'un plan maximisé prend le débit obtenu (`targets` du plan). Les deux utilisent `formatQuantity`, qui n'affiche pas 0 pour un très petit débit (D-82).
- Le 422 `unbounded-plan` est la variante `unbounded` de `Problem` ; `plan-problem` émet `switchToFixed` ; la page appelle `changeMode('FIXED')` et donne le focus au bouton « Débit fixe », le bandeau disparaissant avec la réponse.

## Recherches du MAM (D-99 à D-101)

- `CatalogState.mamResearch` lit `GET /api/mam-research` au démarrage ; il compte dans `catalogLoading`, `catalogFailed` et `retryCatalog`.
- `mamResearchIds` est un champ du modèle du panneau Objectif ; `MamResearch` (`planner/objective/mam-research/`) l'affiche : un groupe par arbre (`role="group"`), une `mat-checkbox` par recherche, décrite par les recettes qu'elle débloque (`aria-describedby`), en-tête « Recherches du MAM · N cochée(s) ». L'état replié appartient au panneau ; « Réinitialiser » vide et replie. `mamResearchIds` ne part que s'il n'est pas vide.
- Arbres repliables (D-102) : le nom d'un arbre est un `<button>` (`.mam-tree-toggle`, `aria-expanded`, `aria-controls`) suivi du compte de ses cases cochées. Tous repliés au départ ; les ids dépliés sont un `signal` local de `MamResearch`, hors formulaire, que « Réinitialiser » ne touche pas. Les cases d'un arbre replié ne sont pas rendues (`@if`) : un test qui coche une case déplie d'abord son arbre.
- Alternatives accordées (D-100) : le panneau calcule `grantedAlternates`, les `RecipeRefDto` `alternate` des recherches cochées, une fois chacune, et le passe à `AlternateRecipes`. Le groupe s'affiche donc même si `GET /api/alternate-recipes` manque.
  - Une alternative accordée sort de la chip-listbox et du champ d'ajout pour un `mat-chip-set` à part (`.granted-chips`, chips `highlighted` sans action ni case : `disabled` les grisait au point d'effacer le surlignage). Le groupe est un conteneur `role="group"` nommé par la légende « Acquises par une recherche du MAM cochée », car le chip-set a le rôle presentation.
  - Exception : une alternative cochée à la main reste cochée dans la liste tant que le switch est actif. Hors de la liste, la chip-listbox la retirerait de la sélection au prochain clic. Switch coupé, la liste est inactive et ne touche pas à la sélection, et la chip passe dans le groupe.
  - Décocher une alternative accordée l'envoie dans le groupe. Sa chip disparaît avec le focus, et `keepFocus` le rend à la liste, ou au champ d'ajout.
  - Une alternative accordée ne part jamais dans `alternateRecipeIds` du seul fait d'être accordée.

## Vue Graphe (D-38 à D-48)

- Foblex Flow (`@foblex/flow`) pour le rendu, le zoom, le déplacement et la mini-carte, installé **sans `ng add`** : pas de thème Foblex dans `angular.json` (D-33). Ses chemins, marqueurs et sa mini-carte sont stylés dans `plan-graph.scss`, en encapsulation `None`, préfixé par `app-plan-graph`.
- La mise en page est **maison** : `planner/results/plan-graph/plan-layout.ts`, fonction pure testée sans DOM, qui appelle `@dagrejs/dagre`. Les tailles de nœud (`NODE_WIDTH`, `NODE_HEIGHT`…) y sont des constantes : les garder alignées sur `graph-node.scss`.
- Liens (D-87) : chaque lien suit les points de passage de dagre (`f-connection-waypoints` invisibles), complétés par `layoutPlan` de coudes au milieu de l'espace libre entre deux rangs : tout le tracé est à angles droits, et Foblex n'a plus de chemin à choisir (seul, il longe la colonne des libellés). Son libellé n'est **pas** un `fConnectionContent`, que Foblex repousse près d'un bout du lien, mais un `fNode` sans connecteur à la place réservée par dagre (`labelBox`, taille par `fNodeSize` : Foblex efface le `width` d'un nœud sans taille), masqué dans la mini-carte par `fMinimapClass`.
- Largeur des libellés (D-90) : `layoutPlan` reçoit une `LabelMeasure` ; `PlanGraph` lui passe `createLabelMeasure` (`plan-graph/label-measure.ts`), qui lit la police sur une sonde `.edge-label` posée un instant dans l'hôte et mesure avec un canvas. Le style du libellé reste donc dans `plan-graph.scss` seul. Sans canvas (jsdom : `test-setup.ts` fournit un `getContext` qui renvoie `null`), l'estimation de 7 px par caractère sert de repli. Police pas encore chargée (D-104) : le graphe n'est pas rendu (`graphs` vide, la zone reste) tant que `document.fonts.load` n'a pas répondu, au plus `FONT_WAIT_MS` = 1000 ms ; il est ensuite rendu une seule fois et jamais recréé pour la police (`fontSettled`). Les tests simulent `document.fonts` et le délai avec des fake timers.
- Mini-carte (D-43, D-91, D-93) : `minimapOffered` (échelle d'ajustement sous 0,6) décide si elle est proposée ; `minimapHidden`, `model()` relié à `PlanView` comme l'orientation, si l'utilisateur l'a masquée. Le bouton de la barre est toujours là, avec un libellé et une icône fixes ; `aria-pressed` et le fond portent le choix de l'utilisateur (« affichée »), même quand le bouton est inactif, et non l'état à l'écran. Pas d'`aria-keyshortcuts` : `m` n'agit que sur la zone. Non proposée : `disabledInteractive` (focalisable, `aria-disabled`), qui reçoit encore les clics, d'où la garde de `toggleMinimap`. Vérifier un nom d'icône dans `node_modules/material-symbols/index.d.ts` : un nom inconnu s'affiche en texte brut, et jsdom ne le voit pas.
- La zone est suivie par un `ResizeObserver` qui réajuste le plan après 150 ms (D-88). `scrollbar-gutter: stable` (`styles.scss`, D-89) l'empêche de réagir à l'apparition d'une barre de défilement : ne pas le retirer, `web.yml` le vérifie. Les tests le pilotent avec une doublure déclenchable (`vi.stubGlobal`) ; ailleurs, celle de `test-setup.ts` reste inerte.
- Vérifier les API de Foblex dans `node_modules/@foblex/flow/AI.md` et `index.d.ts`, ne pas les deviner. `FMediator` vient de l'injecteur de `<f-flow>`, pas de celui du composant. Lire l'échelle avec `fitScale()` (pure) : `getScale()` renvoie l'ancienne échelle juste après `fitToScreen`.
- Tests : `src/test-setup.ts` fournit un `ResizeObserver` inerte (absent de jsdom) ; les avertissements `FF1002` (hauteur nulle) dans les tests sont attendus. La géométrie se vérifie à la main dans le navigateur.

## Erreurs (D-36)

ProblemDetail `/problems/<code>` : 400 `invalid-request` → erreurs sur les champs ; 400 `unknown-reference` → bandeau ; 422 `infeasible-plan` → bandeau, et plan partiel affiché comme un plan s'il existe ; 422 `unbounded-plan` → bandeau « Production illimitée » et « Passer en débit fixe » ; 500 ou réseau → « Le serveur ne répond pas. » et « Réessayer ». Le `detail` est déjà en français : on l'affiche tel quel.

## Tests

- Vitest + TestBed ; harnesses d'Angular Material pour piloter les contrôles ; `provideHttpClientTesting` pour HTTP, jamais un vrai back-end. Noms des tests en français, qui décrivent le comportement.
- TypeScript `strict` et `strictTemplates`, pas de `any`.

## Image Docker (D-57)

Le conteneur `front` sert le build de production avec nginx, configuré hors de ce dossier dans `docker/nginx/` : `nginx.conf` (fallback SPA, `no-cache` pour `index.html`, cache `immutable` d'un an pour les fichiers hachés `nom-XXXXXXXX.ext` du build (D-67), gzip, relais de `/api/`, `/v3/api-docs` et `/swagger-ui` vers le conteneur `back`, `/actuator` en 404) et `nginx-proxy.conf` (en-têtes `X-Forwarded-*` dont le back a besoin pour accepter un POST de même origine). **Une route ne doit pas finir par un segment contenant un point** : nginx la prendrait pour un fichier et répondrait 404. Voir la section Docker du [CLAUDE.md racine](../CLAUDE.md).

## CI (D-37)

`.github/workflows/web.yml` (Node 24 : `npm ci`, lint, test, build), déclenché par `copilot-web/**` et `copilot-app/openapi.json` ; `maven.yml` ignore `copilot-web/**`. Les deux étant filtrés par chemins, **aucun ne doit être un check obligatoire** de la protection de branche : une PR qui ne les déclenche pas resterait bloquée.
