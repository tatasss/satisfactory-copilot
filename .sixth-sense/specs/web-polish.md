# Spec — Finitions du client et du front (`feat/web-polish`, roundtable du 2026-11-28)

Traite quatre points ouverts de `CONTEXT.md` : polices Google Fonts, cache HTTP du front, accessibilité pendant un calcul, liste de chips longue. Décisions numérotées **D-66 à D-69** (D-58 à D-65 sont pris par `feat/mcp-server`).

Branche `feat/web-polish` partie de `master`, dans un worktree séparé (le checkout principal reste à l'autre session). Hors périmètre : `copilot-app`, `copilot-application`, `copilot-mcp`, `copilot-solver`.

## D-66 — Polices et icônes hors ligne

- Retirer de `src/index.html` les deux `<link>` Google Fonts et les deux `preconnect`.
- Dépendances npm (versions exactes) : `@fontsource/roboto` (300, 400, 500), `@fontsource/roboto-mono` (400, 500), `material-symbols` (outlined seul).
- Import dans `src/styles.scss` des fichiers CSS par graisse (`@fontsource/roboto/300.css`…), qui couvrent tous les sous-ensembles avec `unicode-range` (le navigateur ne télécharge que ceux dont il a besoin), et de `material-symbols/outlined.css`. La classe `material-symbols-outlined`, déjà posée par `MatIconRegistry.setDefaultFontSetClass`, reste la même.
- Le build copie les polices dans `media/` avec un hachage (`outputHashing: all`). Les noms de famille (`Roboto`, `Roboto Mono`) ne changent pas.
- **Budget** : le budget `initial` ne compte que JS et CSS, pas les polices. À mesurer au build : si le CSS de `material-symbols` ou de fontsource fait dépasser l'avertissement de 800 ko, le signaler plutôt que relever le budget sans le dire.
- **Test** : un test Vitest lit `src/index.html` et vérifie qu'il ne cite ni `fonts.googleapis.com` ni `fonts.gstatic.com`. Vérification à la main dans le navigateur, réseau coupé vers Google : icônes affichées en glyphes et Roboto Mono présente sur les nombres.

## D-67 — Cache long des fichiers hachés (nginx)

- Dans `docker/nginx/nginx.conf`, une location placée **avant** la règle des fichiers : `location ~ -[A-Z0-9]{8}\.[A-Za-z0-9]+$` avec `add_header Cache-Control "public, max-age=31536000, immutable";` (**sans `always`**, pour qu'un 404 ne soit pas mis en cache un an) et `try_files $uri =404;`.
- `index.html`, `favicon.ico`, `3rdpartylicenses.txt` et les routes d'Angular gardent `no-cache`.
- Commentaire du bloc « Client Angular » mis à jour : index.html revalidé, fichiers hachés immuables.
- **Test de fumée** dans `.github/workflows/docker.yml` : extraire de `index.html` le nom d'un fichier `main-XXXXXXXX.js`, vérifier `cache-control: public, max-age=31536000, immutable` ; vérifier qu'un fichier du dossier `media/` (une police lue dans le CSS de `styles-….css`) répond 200 avec le même en-tête ; vérifier qu'un nom haché absent (`/main-AAAAAAAA.js`) répond 404 sans cet en-tête ; `/` garde `no-cache`.
- Vérification locale : `docker compose up -d --build`, puis les mêmes `curl -I`.

## D-68 — Accessibilité pendant un calcul

- `plan-view.scss` : `opacity: 0.5` → `0.75` sur `.content.busy`. Le contraste du texte secondaire (`--mat-sys-on-surface-variant` sur `--mat-sys-surface-container`) est mesuré dans le navigateur, composition de l'opacité comprise : la valeur est retenue si elle donne au moins 4,5:1, sinon la plus faible atténuation qui le donne (consigné dans la PR).
- Région d'annonce dans `planner-page` : `<p class="cdk-visually-hidden" role="status">` (aria-live polite implicite), présente dans le DOM dès le départ (une région ajoutée en même temps que son texte n'est pas annoncée de façon fiable). Son texte vient d'un `computed` de `PlannerState` (ou de la page) :
  - calcul en cours → « Calcul du plan… » ;
  - dernier calcul terminé avec un plan **complet** → « Plan calculé » ;
  - erreur (bandeau `role="alert"` déjà annoncé), 422 avec plan partiel compris, ou aucun calcul encore lancé → vide.
- **Tests TestBed** (`planner-page.spec.ts`) : région vide au départ, « Calcul du plan… » pendant la requête, « Plan calculé » après un 200, vide après un 500 et après un 422 partiel.

## D-69 — Repli de la liste de chips

- Constante nommée `FOLDED_CHIP_COUNT = 6` dans `alternate-recipes.ts`.
- Liste repliée : les **6 premières chips proposées, dans l'ordre actuel**, plus toute chip cochée placée au-delà, ajoutée à la suite dans le même ordre. Cocher ou décocher une chip visible ne déplace donc rien ; une chip cochée n'est jamais cachée. (Écart assumé avec « cochées d'abord » : remonter une chip au moment où on la coche ferait sauter la liste sous le pointeur.)
- Bouton texte (`mat-button`) sous la liste, seulement s'il reste des chips cachées : « Voir les N autres » replié, « Réduire » déplié, avec `aria-expanded` et `aria-controls` sur la liste. État `expanded` local au composant (signal), gardé d'un plan à l'autre.
- Un `computed` `visible` (fonction pure testable : `foldChips(proposed, selected, expanded, count)` dans le composant ou `shared/`) alimente le `@for` ; `hiddenCount` alimente le libellé.
- **Tests** (`alternate-recipes.spec.ts`, harnesses) : 6 chips ou moins → pas de bouton ; 19 proposées → 6 visibles et « Voir les 13 autres » ; clic → 19 visibles et « Réduire », `aria-expanded="true"` ; une alternative cochée au-delà de la 6ᵉ reste visible repliée (7 chips, « Voir les 12 autres ») ; cocher une chip visible ne change pas l'ordre.

## CONTEXT.md et docs

- `docs/decisions.md` : nouvelle section « Finitions du client et du front (roundtable du 2026-11-28, D-66 et suivantes) ».
- `CONTEXT.md` : lignes D-66 à D-69 dans l'index ; dans « Points ouverts », modifications **ciblées** : retirer « Liste de chips longue », « Polices chargées depuis Google Fonts », « Accessibilité pendant un calcul », « Cache HTTP du front » ; ajuster « Routes d'Angular » (le build a désormais un sous-dossier `media/` : `/media/` répondrait 403) ; ajouter les limites nouvelles relevées en revue.
- `copilot-web/CLAUDE.md` et `CLAUDE.md` racine (section Docker) : polices auto-hébergées, cache `immutable` des fichiers hachés.
- Spec copiée dans `.sixth-sense/specs/etape-8-web-polish.md`.

## Déroulé

Tâches en TDD dans cet ordre : D-69 (chips), D-68 (annonce puis contraste), D-66 (polices), D-67 (nginx + fumée). Puis `npm run lint`, `npm test -- --watch=false`, `npm run build`, build et test de fumée Docker en local, vérification dans le navigateur, Dylan Dog une fois à la fin, PR vers `master` (jamais mergée).
