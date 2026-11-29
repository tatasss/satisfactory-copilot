# Points ouverts — Client (`copilot-web`)

- **Recherches du MAM, côté client (`feat/web-mam-research`, D-99 à D-101 ; limites acceptées)** :
  - **Rien n'est gardé entre deux visites** : comme le reste du formulaire, les recherches cochées sont perdues au rechargement de la page.
  - **Un échec de `GET /api/mam-research` seul** (front déployé avant le back, hors compose) affiche le bandeau général « Les données du jeu sont indisponibles », comme toute lecture du catalogue (D-85, revue Dylan Dog).

- **Formulaire, suite (`feat/web-form-open-points`, D-108, revues du 2026-11-29 ; limites acceptées)** :
  - **Réinitialiser pendant le chargement du catalogue** (revue Dylan Dog) : la restauration de « Réessayer » a lieu quand même une fois le catalogue lu, la page n'étant pas prévenue de la réinitialisation ; préexistant pour un formulaire `dirty`.
  - **Bandeau d'instantané illisible au démarrage** (revue Dylan Dog) : son `role="alert"` est rendu avec la page, chargée en lazy ; l'annonce par un lecteur d'écran n'est pas vérifiée. Avec un catalogue en échec, deux alertes partent ensemble.

- **Finitions du client, suite (`feat/web-polish-open-points`, D-109, D-110, revues du 2026-11-29 ; limites acceptées)** :
  - **Alternative ajoutée devenue proposée** (D-109, revue Dylan Dog) : une alternative ajoutée par le champ dont le produit devient l'objectif ou un item du plan entre dans la fenêtre à son rang, et peut faire passer la 6ᵉ chip non cochée sous le repli ; c'est la règle de D-109.
  - **Libellés encore confondus** (D-110, revue Dylan Dog) : deux items de même nom et de même forme gardent le même libellé, et un libellé suffixé peut égaler le nom d'un autre item (« Azote (gaz) ») ; aucun cas dans les vraies données.
  - **Nom seul hors du panneau Objectif** (D-110, revue Dylan Dog) : plafonds, cartes, alertes, Tableau, graphe et titre du plan montrent encore le nom seul ; sans effet tant qu'aucun nom n'est en double.

- **Vue Graphe, suite (`feat/web-graph-open-points`, D-103 à D-107, revues du 2026-11-29 ; limites acceptées)** :
  - **Zone vide pendant l'attente de la police** (D-104) : si `document.fonts.load` ne répond pas, chaque nouveau plan ou bascule d'orientation montre la zone vide jusqu'à 1 s, l'ancien graphe étant retiré tout de suite. Inatteignable avec les polices embarquées (D-66) ; piste : retenir l'échéance pour la session.
  - **Parcours OpenAPI partiel** (D-107) : les mots-clés OpenAPI 3.1 (`prefixItems`, `not`, `if`/`then`/`else`…) et un `requestBody` en `$ref` vers `components/requestBodies` ne sont pas suivis ; aucun DTO n'en a, et `OpenApiContractTest` verrait la dérive d'`openapi.json`.
- **Finitions du client (`feat/web-polish`, D-66 à D-69, revue Dylan Dog du 2026-11-28 ; limites acceptées)** :
  - **Police d'icônes de 4 Mo** (D-66) : `material-symbols` est une police variable complète, téléchargée une fois puis gardée un an (D-67). Au premier chargement sur un réseau lent, les icônes restent invisibles jusqu'à 3 s (`font-display: block`). Piste : un sous-ensemble des icônes utilisées, ou des SVG.
  - **404 d'un nom haché sans `Cache-Control`** (D-67) : voulu pour ne pas cacher un 404 un an, mais un CDN ou un reverse proxy devant le front applique alors son propre défaut.
  - **Règle des fichiers hachés large** (D-67) : tout fichier `nom-XXXXXXXX.ext` (8 lettres ou chiffres, casse mélangée pour les chunks lazy depuis D-92) est servi `immutable`, haché ou non ; `public/` ne contient que `favicon.ico`.
- **Front MAXIMISE, suite (D-80 à D-84, revue Dylan Dog du 2026-11-28 ; limites acceptées)** :
  - **Une erreur serveur sur un plafond bloque le changement de mode** : tant que le plafond refusé n'est pas modifié, la bascule change le mode sans calculer (D-81) ; la section se déplie et l'erreur reste visible.
  - **Bandeau « Production illimitée » maintenu** quand « Passer en débit fixe » ne peut pas calculer : son texte reste juste (le plan n'a pas été recalculé), le focus va au champ en erreur.
