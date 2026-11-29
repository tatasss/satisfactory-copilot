# Spec — Points ouverts de la vue Graphe (D-103 à D-107)

- Statut : **validée le 2026-11-29** (choix A à F acceptés)
- Une PR : `feat/web-graph-open-points`, depuis `master` @ merge de la PR #34.
- Spec précédente : `.sixth-sense/specs/web-mam-tree-collapse.md`
- Fonctionnalité front (points 1 à 5) et back (point 6).

## Objectif

Fermer les six points de la section « Vue Graphe » de `docs/points-ouverts.md` : chacun est corrigé, ou passé dans `docs/historique.md` comme tranché quand il est inatteignable ou voulu. La section disparaît de `points-ouverts.md`.

## Hors périmètre

- Les autres sections du client (« Finitions du client », « Front MAXIMISE, suite »).
- Aucun changement du contrat REST ni du solveur.

## Comportement

### 1. Vue du plan qui ne se charge pas (D-92 → D-103)

1. « Réessayer » du bandeau `@error` garde le formulaire : avant de recharger la page, `PlannerPage` écrit dans `sessionStorage` (clé `copilot.pending-plan`) le modèle du formulaire et le mode. Au démarrage, si la clé est présente, elle est lue puis effacée, le formulaire est rempli une fois le catalogue chargé, et le plan est recalculé. Lecture et écriture dans un `try/catch` : sans stockage, on recharge comme aujourd'hui.
2. Le texte du bandeau devient « La vue du plan n'a pas pu se charger. Réessayer recharge la page en gardant ton formulaire. »
3. Annonce (D-68) : quand le bloc `@error` est affiché, `announcement` est vide (le bandeau `role="alert"` parle déjà) au lieu de « Plan calculé ». Le bloc `@error` le signale à `PlannerState` (`viewFailed`).
4. Garde de `web.yml` : en plus de Foblex (`f-flow`), dagre (repéré par une chaîne propre à dagre, par exemple `"nodesep"` dans son code de mise en page) doit être dans le chunk de la vue, ni dans `main-*` ni dans celui du formulaire.
5. La barre « Chargement de la vue du plan… » quand le calcul revient avant le préchargement est le comportement voulu de D-92 : passée dans l'historique.

### 2. Police des libellés attendue avant la première mise en page (révise D-90 → D-104)

1. Si `document.fonts.check(police, textes des libellés)` est faux, `PlanGraph` ne rend pas encore le graphe : il attend `document.fonts.load`, au plus `FONT_WAIT_MS` = 1000 ms. La zone garde sa taille (le graphe est déjà masqué jusqu'à son ajustement par `withInitialView`).
2. Police arrivée, ou délai écoulé, ou échec : la mesure est faite et le graphe est rendu puis ajusté, **une seule fois**. Une police arrivée après le délai ne recrée plus le graphe : un zoom ou un déplacement n'est donc jamais effacé. Elle sert au plan suivant (la mesure est recréée au prochain changement de plan si la police est désormais chargée).
3. Un chargement qui échoue est redemandé au plan suivant (plus de drapeau `fontLoading` bloquant).

### 3. Mesure figée (D-90)

Après le point 2, il reste deux cas inatteignables, passés dans l'historique avec leur justification : changement de police CSS en cours de session (aucun thème ne change la police), police refusée par le canvas (la police vient d'un style calculé, toujours valide).

### 4. Item retrouvé par son id (D-105)

1. Les options de l'autocomplétion ont l'id de l'item pour valeur, et `displayWith` affiche son nom. Le champ `itemName` du modèle devient `item` : un id après un choix dans la liste, le texte saisi sinon.
2. `selectedItem` : l'item de cet id ; sinon l'item dont le nom (accents et casse ignorés) est le texte saisi, **s'il est seul** à le porter.
3. Deux items de même nom et texte saisi à la main : erreur « Plusieurs items portent ce nom : choisis-le dans la liste. »
4. Le titre du plan, le filtre des options et l'item de « Mes ressources » restent inchangés à l'écran.

### 5. Erreur de champ du serveur levée au renvoi (D-106)

Soumettre le formulaire (bouton, bascule de mode, « Passer en débit fixe ») efface les erreurs de champ du serveur avant la validation : la même valeur peut être renvoyée, et si le serveur la refuse encore, l'erreur revient avec sa réponse. `PlannerState.dismissFieldErrors()` met `fieldErrors` à vide jusqu'à la prochaine réponse.

### 6. Schémas de requête détectés (D-107)

`OpenApiConfig.REQUEST_SCHEMAS` disparaît : `responsePropertiesRequired` calcule les schémas de requête en parcourant les `requestBody` de toutes les opérations, puis leurs `$ref` imbriqués (propriétés, `items`, `allOf`/`oneOf`/`anyOf`). Un schéma atteint depuis un corps de requête garde ses propres champs obligatoires, même s'il sert aussi en réponse.

## Choix à confirmer

- A. Point 1 : garder `@defer` et rendre « Réessayer » non destructif par `sessionStorage`, plutôt qu'un `import()` manuel avec nouvelle tentative (un chunk disparu après un déploiement ne revient jamais sans recharger, et un import échoué est mis en cache par certains navigateurs).
- B. Point 1 : on restaure le formulaire **et** on recalcule automatiquement.
- C. Point 2 : attente d'au plus 1000 ms ; au-delà, estimation de 7 px par caractère gardée pour ce graphe, sans recréation.
- D. Point 4 : erreur explicite en cas de nom ambigu saisi à la main.
- E. Point 5 : erreurs du serveur effacées à chaque soumission.
- F. Point 6 : parcours des `requestBody` plutôt qu'une annotation à poser sur chaque DTO de requête.

## Fichiers

- `copilot-web/src/app/planner/planner-page/planner-page.{ts,html,spec.ts}`, `planner-state.{ts,spec.ts}`
- `copilot-web/src/app/planner/results/plan-graph/plan-graph/plan-graph.{ts,html,spec.ts}`
- `copilot-web/src/app/planner/objective/objective-panel/objective-panel.{ts,html,spec.ts}`, `copilot-web/src/app/testing/samples.ts`
- `.github/workflows/web.yml`
- `copilot-app/src/main/java/com/satisfactorycopilot/app/api/OpenApiConfig.java`, `copilot-app/src/test/java/com/satisfactorycopilot/app/OpenApiContractTest.java`
- `docs/decisions.md` (D-103 à D-107), index de `CONTEXT.md`, `docs/points-ouverts.md`, `docs/historique.md`, `copilot-web/CLAUDE.md`, `copilot-app/CLAUDE.md`

## Tests

- `planner-page.spec.ts` : « Réessayer » écrit le formulaire dans `sessionStorage` ; au démarrage avec la clé, le formulaire est rempli, le plan recalculé et la clé effacée ; stockage qui lève une exception : rechargement simple.
- `planner-state.spec.ts` : `announcement` vide quand `viewFailed` ; `dismissFieldErrors` vide `fieldErrors` jusqu'à la réponse suivante.
- `plan-graph.spec.ts` (avec un `document.fonts` simulé) : graphe non rendu tant que la police charge ; rendu une fois à l'arrivée ; rendu à l'échéance de 1000 ms ; police arrivée après l'échéance : graphe non recréé ; échec de chargement redemandé au plan suivant.
- `objective-panel.spec.ts` : choix dans la liste envoie l'id ; deux items de même nom (échantillon ajouté) : chacun envoyé avec son id quand il est choisi, erreur « Plusieurs items… » quand le nom est tapé ; une erreur de champ du serveur n'empêche pas de renvoyer la même valeur.
- `OpenApiContractTest` : assertions actuelles gardées ; un DTO de requête imbriqué (`TargetDto`) garde ses champs obligatoires sans liste.

Vérification : `./mvnw -q verify`, puis `npm run lint`, `npm test`, `npm run build` dans `copilot-web/`. Revues Dylan Dog puis Opus à la fin.
