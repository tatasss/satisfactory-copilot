# Spec — Étape 5 : client Angular `copilot-web` (D-28 à D-37)

- Statut : **validée le 2026-11-27** (points à confirmer : tous acceptés)
- Une PR : `feat/web-front`, depuis `master` @ `ee80ec3` (PR #11 mergée).
- Spec précédente : `.sixth-sense/specs/etape-4-app-rest.md`
- Sources :
  - `CONTEXT.md` et `docs/decisions.md`, section « Client Angular » : D-28 à D-37, issues du roundtable du 2026-11-27 ;
  - la maquette, déplacée par cette PR de la racine vers `docs/design/maquette-v1.pdf` ;
  - les bonnes pratiques Angular du MCP `angular-cli` (`get_best_practices`) et le skill `angular-developer` ;
  - les versions relevées sur npm le 2026-11-27 : `@angular/core` et `@angular/material` **22.3.0**, `@hey-api/openapi-ts` **0.99.0**.

## Objectif

Le premier écran du front, l'écran principal de la maquette, branché sur l'API de `copilot-app` : choisir un item, un débit et des alternatives, calculer le plan, lire les 4 cartes, l'alerte de sous-produit et le tableau. Le front ne fait **aucun calcul métier** : il affiche et formate ce que renvoie l'API (D-19).

`copilot-web/` est un dossier à la racine du repo, **pas un module Maven**.

## Hors périmètre

- La vue graphe : le bouton Graphe affiche un emplacement vide « Vue graphe à venir ».
- « Ressources limitées » : la ligne est affichée, désactivée, avec un badge « Bientôt ».
- Authentification, déploiement, SSR, tests e2e, Prettier (D-37).
- Le bouton « ? » de la barre du haut (D-35).
- Les recherches du MAM (point ouvert, v2) : les items concernés répondent 422 `UNREACHABLE`, que le front affiche comme tel (D-36).

## Versions

| Outil | Version | Remarque |
|-------|---------|----------|
| Angular, CLI, Material, CDK | 22.3.x | dernière stable, `ng new` sans version imposée |
| `@hey-api/openapi-ts` | **0.99.0, épinglée sans `^`** | 0.x : une mineure peut casser l'API (D-29) |
| `angular-eslint` | celle que pose `ng add` | |
| Node | 24 (local : 24.22.1, CI : `24`) | npm 11 |

## Tranche W0 — Contrat OpenAPI dans `copilot-app` (D-28)

- Un test JUnit `OpenApiContractTest` de `copilot-app` démarre l'application sur la fixture (comme `CopilotApplicationTest`), lit `/v3/api-docs` et le compare à **`copilot-app/openapi.json`** (commité).
  - JSON **normalisé** avant comparaison et écriture : clés d'objet triées, indentation de 2 espaces, fin de ligne `\n`. Le fichier ne bouge donc pas d'une exécution à l'autre.
  - Écart → le test échoue avec un message en français qui donne la commande pour régénérer : `./mvnw -q -pl copilot-app test -Dtest=OpenApiContractTest -Dopenapi.write=true`.
  - Avec `-Dopenapi.write=true`, le test écrit le fichier et passe.
- Le serveur décrit dans le contrat (`servers`) ne doit pas dépendre du port aléatoire du test : le test le retire ou le fixe avant comparaison.
- La maquette est déplacée vers `docs/design/maquette-v1.pdf` ; les références de `docs/decisions.md` et des specs archivées sont mises à jour.

**Critères** : `./mvnw -q verify` passe ; modifier un `@Schema` d'un DTO sans régénérer fait échouer `OpenApiContractTest`.

## Tranche W1 — Squelette, outillage, garde-fous

### Création

- `ng new copilot-web` dans le dossier existant (qui contient déjà `CLAUDE.md`) : SCSS, routage, sans SSR, sans git, préfixe `app`. Zoneless et Vitest sont les défauts de la CLI 22.
- `ng add @angular/material` : thème prêt à l'emploi **`cyan-orange`** (D-33), typographie Material, animations.
- Polices : `Roboto` et `Roboto Mono` (Google Fonts), icônes **Material Symbols Outlined**.
- `ng add angular-eslint`.
- TypeScript `strict` et `strictTemplates`.

### Client généré (D-29)

- `openapi-ts.config.ts` : `input: '../copilot-app/openapi.json'`, `output: 'src/app/api/generated'`, plugins `@hey-api/client-angular` et `@angular/common` (`httpRequests: true`, `httpResources: true`).
- Scripts npm : `gen:api` ; `prebuild`, `pretest`, `prestart` et `prelint` lancent `gen:api`.
- `src/app/api/generated/` est dans `.gitignore` et exclu du lint.
- URL de base du client : **relative** (`''`). En dev, `proxy.conf.json` redirige `/api` vers `http://localhost:8080`, branché sur `ng serve` dans `angular.json`.

### Garde-fous (à faire en premier, avant tout composant)

1. **D-29** : le code généré compile avec Angular 22.3 (`ng build`), et un `httpResource` généré sur `GET /api/items` fonctionne dans un test avec `provideHttpClientTesting`. Sinon : repli sur `openapi-typescript` (types seuls) et un service fin écrit à la main ; je te préviens avant de continuer.
2. **D-32** : `[formField]` des Signal Forms se lie à `mat-slide-toggle` et `mat-chip-listbox` (ou `mat-chip-option`). Sinon : ces deux contrôles sont pilotés par un signal et `(change)`, le reste du formulaire reste en Signal Forms.
3. Le mécanisme d'**erreurs serveur** des Signal Forms (via `submit`) permet d'attacher une erreur de 400 à un champ. Sinon : `PlannerState` expose les erreurs par champ et le panneau les affiche sous le champ.

Chaque garde-fou fait l'objet d'un commit séparé ; son résultat est consigné dans la PR.

### CI (D-37)

- `.github/workflows/web.yml` : déclenché sur `push` et `pull_request` vers `master` avec `paths: ['copilot-web/**', 'copilot-app/openapi.json', '.github/workflows/web.yml']`. `working-directory: copilot-web`, Node 24 avec cache npm (`cache-dependency-path: copilot-web/package-lock.json`). Étapes : `npm ci`, `npm run lint`, `npm test -- --watch=false`, `npm run build`.
- `.github/workflows/maven.yml` : `paths-ignore: ['copilot-web/**']` sur `push` et `pull_request`.
- Aucun des deux workflows n'est un check obligatoire (noté dans `copilot-web/CLAUDE.md`).

### `copilot-web/CLAUDE.md`

Mise à jour du socle existant (court) :
- retirer « `OnPush` sur chaque composant » (défaut en v22, ne pas l'écrire) ; `@Service` au lieu de `@Injectable({providedIn: 'root'})` ; Signal Forms au lieu de « formulaires typés » ;
- **un dossier par composant, trois fichiers `.ts` / `.html` / `.scss`**, jamais de template ni de style inline (choix du projet, contre le guide) ;
- organisation des dossiers (D-31) et nommage sans suffixe `.component` ;
- client généré : ne jamais l'éditer ni écrire un type d'API à la main ; régénérer avec `npm run gen:api` ; un changement de contrat se fait côté `copilot-app` (D-28) ;
- couleurs : seulement les jetons `--mat-sys-*` (D-33) ;
- commandes (`npm start`, `npm test`, `npm run lint`, `npm run build`) et le back-end à lancer pour le dev ;
- l'avertissement sur les checks obligatoires (D-37).

**Critères** : `npm ci && npm run lint && npm test -- --watch=false && npm run build` passe dans `copilot-web/` ; `npm start` sert une page vide stylée en sombre, `/api/items` passe par le proxy.

## Tranche W2 — Accès à l'API et état (D-30, D-36)

### Arborescence (D-31)

```
copilot-web/src/app/
  app.ts|html|scss, app.config.ts, app.routes.ts   ← route '' → planner (lazy)
  api/
    generated/            ← non commité
    api.config.ts         ← configuration du client généré (URL de base)
    problem.ts            ← lecture d'un ProblemDetail depuis une HttpErrorResponse
  shell/top-bar/
  planner/
    planner-page/
    planner-state.ts
    objective/objective-panel/, objective/alternate-recipes/
    results/summary-cards/, results/byproduct-alerts/, results/plan-view/,
    results/plan-table/, results/graph-placeholder/, results/plan-problem/
  shared/
    format/               ← fonctions et pipes purs de formatage
    problem-banner/
```

### `problem.ts`

Transforme une erreur HTTP en union typée, **avec les types générés** (aucun type d'API écrit à la main) :
- `invalid-request` (400, `errors[]`) ; `unknown-reference` (400) ; `infeasible` (422, extensions `InfeasibleDto`) ; `unavailable` (500, erreur réseau, statut 0, corps illisible).
- Le `detail` est affiché tel quel (déjà en français) ; pour `unavailable`, le texte est fixe : « Le serveur ne répond pas. »

### `PlannerState` (`@Service`, D-30)

- Lectures du catalogue par les `httpResource` générés : `items` et `alternateRecipes`, chargés au démarrage.
- `submitted: Signal<PlanRequest | undefined>` : la dernière requête soumise ; `undefined` avant le premier calcul et après `reset()`.
- `plan` : ressource dérivée de `submitted` (rien n'est envoyé tant qu'il vaut `undefined`). Un nouveau `calculate()` annule la requête en cours.
- `calculate(request)`, `reset()`, `retry()`.
- `computed` exposés : `displayedPlan` (la réponse 200, ou le `partialPlan` d'un 422), `scale` (λ du 422, sinon 1), `problem` (union de `problem.ts`), `isCalculating`, `planItemIds` (items des entrées et sorties des `steps`, pour D-34), `itemsCount`, `alternatesCount`.
- Pendant un calcul, `displayedPlan` garde le plan précédent (affiché atténué par les résultats, D-36).

### Formatage (`shared/format/`)

Fonctions pures et pipes purs, locale `fr-FR` enregistrée au démarrage :
- `formatNumber` : au plus 2 décimales, sans zéros inutiles (`2,67`, `120`, `0,5`) ;
- `formatRate(rate, form)` : `120 /min` (SOLID), `240 m³/min` (LIQUID, GAS) ;
- `formatPower({min, max})` : `≈ 438 MW` si min = max, sinon `400 – 520 MW` ;
- `formatPercent` : `88,9 %` ;
- `pluralLabel(name, rate, form)` : `Ordinateur(s)` pour un SOLID de débit ≥ 2, nom inchangé sinon (D-35).

**Critères** : tests Vitest de `problem.ts` (un cas par type, plus le statut 0 et un corps non JSON), de `PlannerState` avec `provideHttpClientTesting` (aucune requête avant `calculate` ; plan 200 ; 422 partiel → `displayedPlan` = `partialPlan` et `scale` ; 422 λ = 0 → pas de plan ; nouveau calcul qui annule le précédent ; `reset` ; `retry`) et du formatage (arrondis, unités, intervalle, pluriel).

## Tranche W3 — Barre du haut et panneau Objectif (D-32, D-34, D-35)

### Barre du haut

Icône Material Symbols `factory` en primaire, « Satisfactory Copilot », sous-titre « Planificateur d'usine ». À droite, un badge « Données du jeu · N items » (`items`) ; pendant le chargement « Données du jeu… » ; en erreur, badge en couleur d'erreur « Données du jeu indisponibles ».

### Panneau Objectif

Modèle Signal Forms : `{ item: Item | null, rate: number | null, alternatesEnabled: boolean, alternateIds: string[] }`. Défauts : `null`, `null`, `false`, `[]`.

- **Item à produire** : `mat-autocomplete` sur `items`, filtre côté client insensible à la casse et aux accents, sur le nom ; l'option affiche le nom. Requis.
- **Débit voulu** : `matInput` numérique, suffixe `/min` ou `m³/min` selon la forme de l'item choisi (`/min` sans item). Requis, dans [10⁻⁶, 10⁹] (D-17), messages en français.
- **Recettes alternatives** (D-34) : titre, sous-titre « N débloquables via les disques durs » (`alternatesCount`), `mat-slide-toggle`.
  - Chips proposées : les alternatives dont `outputs[0].item.id` est l'item choisi ou appartient à `planItemIds` ; plus celles déjà cochées. Triées par nom.
  - Un champ « Ajouter une alternative » (`mat-autocomplete` sur toutes les alternatives non proposées) ajoute la recette choisie aux chips, cochée.
  - Switch désactivé : chips et champ visibles mais désactivés, la sélection est gardée.
- **Ressources limitées** : ligne désactivée avec un badge « Bientôt ».
- **Réinitialiser** (bouton texte) : formulaire aux défauts et `state.reset()`.
- **Calculer le plan** (bouton plein, icône `arrow_forward`) : si le formulaire est invalide, marque les champs touchés et n'envoie rien ; sinon `state.calculate({targets: [{itemId, ratePerMinute}], alternateRecipeIds})`, avec `alternateRecipeIds` = la sélection si le switch est activé, sinon absent. Pendant le calcul, libellé « Calcul… », jamais désactivé (D-36).
- **Erreurs 400 `invalid-request`** : `targets[0].itemId` → Item, `targets[0].ratePerMinute` → Débit, `alternateRecipeIds…` → sous les chips ; un champ non reconnu va dans le bandeau d'erreur.
- **Catalogue indisponible** : bandeau d'erreur « Réessayer » en tête du panneau (D-36).

**Critères** : tests de composants avec les harnesses Material : filtrage de l'autocomplétion (accents) ; suffixe d'unité selon la forme ; validation (requis, bornes) sans requête envoyée ; requête envoyée avec et sans alternatives selon le switch ; chips proposées avant et après un plan ; ajout d'une alternative par le champ ; Réinitialiser ; erreur de champ d'un 400 affichée sous le bon champ ; badge de la barre du haut dans ses trois états.

## Tranche W4 — Résultats (D-35, D-36)

### Mise en page (`planner-page`)

- Large (≥ 960 px) : colonne gauche de 280 px (panneau Objectif, puis alertes de sous-produit), colonne droite (cartes, puis plan).
- Étroit (< 960 px) : une seule colonne, **le panneau Objectif au-dessus des résultats**, alertes sous les cartes ; cartes en 2 × 2, en 1 colonne sous 600 px ; le tableau défile horizontalement dans son conteneur, jamais la page.
- CSS Grid et media queries dans les `.scss`, sans `BreakpointObserver`.

### Avant le premier calcul

Zone des résultats : un état vide « Choisis un item et un débit, puis calcule le plan. » ; ni cartes ni tableau.

### Cartes, alertes, plan

- Cartes, alertes et tableau exactement comme D-35.
- Titre : « Plan de production · 5 Ordinateur(s) /min », construit sur la requête **soumise**, pas sur le formulaire en cours.
- Bascule `mat-button-toggle-group` Graphe / Tableau, **Tableau par défaut** (le graphe n'est pas fonctionnel) ; Graphe → `graph-placeholder`, « Vue graphe à venir ».
- Tableau : `mat-table`, colonnes Machine, Recette (badge « alt » si `recipe.alternate`), Nombre, Horloge, Production, Puissance ; nombres alignés à droite en `Roboto Mono` ; ligne Total.

### Chargement et erreurs (D-36)

- Calcul en cours : `mat-progress-bar` indéterminée en haut du panneau du plan, résultats précédents atténués (`opacity`) et `aria-busy`.
- `plan-problem` : bandeau selon `problem` — `unknown-reference` (detail) ; `infeasible` `UNREACHABLE` (detail, objectifs inatteignables, sources manquantes) ; `infeasible` λ = 0 (detail, goulots : « Plafond d'extraction atteint : X », « X ne peut pas rester en surplus ») ; `infeasible` avec `partialPlan` (bandeau tertiaire « Objectif inatteignable : ce plan produit 63 % du débit demandé », detail, goulots, **puis le plan partiel affiché normalement**) ; `unavailable` (« Le serveur ne répond pas. » et « Réessayer » → `state.retry()`).
- Bandeaux en `role="alert"`.

### Accessibilité

Libellés explicites sur chaque contrôle, navigation au clavier, focus visible, contrastes AA du thème, en-têtes de colonnes du tableau, `aria-live` sur les bandeaux.

**Critères** : tests de composants : cartes sur une réponse d'exemple (valeurs et formats de D-35, intervalle de puissance) ; aucune alerte sans sous-produit, une par sous-produit sinon ; tableau dans l'ordre des `steps`, badge alt, total ; bascule Graphe/Tableau ; état vide ; chaque bandeau de `plan-problem` ; plan partiel affiché sous son bandeau ; barre de progression et plan atténué pendant un calcul.

## Fin de la fonctionnalité

1. `./mvnw -q verify` et, dans `copilot-web/`, lint, tests et build passent.
2. Vérification manuelle dans le navigateur avec le back-end lancé sur les vraies données (`SATISFACTORY_DOCS_DIR`) : un plan de 5 Ordinateurs, un objectif MAM (422 `UNREACHABLE`), un objectif plafonné (422 partiel), back-end arrêté, écran étroit. Captures dans la PR.
3. Dylan Dog **une seule fois**, sur toute la PR, puis code review et traitement des retours.
4. PR `feat/web-front` : résumé de la spec, choix faits (D-28 à D-37 et résultats des garde-fous de W1), résultat de la review. Points ouverts nouveaux reportés dans `CONTEXT.md`.

## Points confirmés à la validation (2026-11-27)

- **Tableau par défaut** sur la bascule (la maquette montre Graphe coché, mais le graphe est hors périmètre).
- **Défauts du formulaire** : aucun item et débit vide (la maquette montre « Ordinateur, 5 », qui sont des valeurs d'exemple).
- **Point de rupture** du responsive à 960 px.
- **Une seule PR** pour W0 à W4 (W0 touche `copilot-app`), plutôt qu'une PR séparée pour le contrat.
