# copilot-web — Tableau de bord « Mon usine » (D-114 à D-125)

Règles de `copilot-web` propres à l'écran `/usine` (`src/app/factory/`), à lire avant d'y toucher. Les règles du module sont dans [copilot-web/CLAUDE.md](../../copilot-web/CLAUDE.md) ; la forme de la sauvegarde est dans [sauvegarde.md](sauvegarde.md).

## Écran

Route `/usine`, chargée en lazy (`factory/factory-page`), titre « Mon usine · Satisfactory Copilot ». La barre du haut (`shell/top-bar`) porte les liens « Planificateur » (`/`) et « Mon usine » (`/usine`) : des `routerLink` seuls, car `shell/` n'importe jamais `planner/` ni `factory/` ; le lien de la page ouverte a `routerLinkActive` (classe `active`) et `aria-current="page"`.

De haut en bas, tout vient du rapport de `SaveState.report()` :

- **Dépôt** (`save-drop`) : bouton « Choisir une sauvegarde » (`<input type="file" accept=".sav">` caché), glisser-déposer sur la zone, région `role="status"` (« partie.sav · Lecture de la sauvegarde… », « Calcul du tableau… », « Tableau prêt. », « Échec du chargement. »), barre de progression pendant la lecture et le calcul, bouton « Retirer la sauvegarde » une fois lue ou refusée, rappel que le fichier reste sur l'ordinateur et dossier des sauvegardes. Le composant n'appelle pas `SaveState` : il émet `chosen` et `cleared`, la page les relaie.
- **Bandeau d'erreur** : `app-problem-banner` (`role="alert"`). Erreur de lecture : le message tel quel ; `Problem` du back (D-36) : son `detail`, déjà en français. Un serveur qui ne répond pas ajoute « Déposez à nouveau la sauvegarde pour réessayer » : pas de « Réessayer », `SaveState` n'a rien à relancer sans le fichier.
- **Invite** « Choisissez une sauvegarde… » : seulement à l'état `idle`, sans erreur.
- **Blocs** : affichés seulement en phase `ready` (jamais l'ancien rapport pendant qu'une autre sauvegarde se lit).
  1. **Bilan par item** (`balance-table`) : `mat-table`, colonnes Item, Produit, Consommé, Net, dans l'ordre du serveur (D-115). Débits avec leur unité : « /min » pour un solide, « m³/min » pour un fluide, selon la forme de l'item du catalogue. Net signé (« −2,5 /min », « +5 /min »), en `--mat-sys-error` s'il est négatif.
  2. **Machines arrêtées ou sous-utilisées** (`underused-list`) : d'abord les extracteurs (une ligne par machine et ressource : « 8 × Foreuse Mk.2 — Minerai de cuivre, dont 3 sous-utilisées »), puis un panneau d'expansion par groupe, ceux des extracteurs en premier, chacun dans l'ordre du serveur (perte décroissante). Titre « 3 × Raffinerie — Plastique », description « −40 /min de Plastique » (« production non lue » pour un extracteur hors eau). Les machines ne sont rendues qu'une fois le panneau déplié (`matExpansionPanelContent`) : productivité, horloge, cause (« En manque d’entrée : Pétrole brut », « Sortie bloquée », D-123) et position en mètres. Sous le bloc, une ligne « Non mesurées, hors bilan » et une ligne « Sans recette » (`ignored.noRecipe`).
  3. **Électricité** (`power-summary`) : cartes Produite, Consommée, Écart ; répartition par générateur et par machine ; note sur le carburant des générateurs (D-124) et, s'il y en a, sur les machines non mesurées.
- **Ignorés** (`ignored-summary`) : une ligne « Absents du catalogue, ignorés : 1 recette, 1 machine, 4 schematics », dépliable (`<details>`) pour voir les ids (D-121). Absente si le catalogue connaît tout.

## Règles d'affichage

- **Noms** : le rapport ne donne que des ids d'items ; la page construit `ItemInfos` (`item-infos.ts`) depuis `CatalogState.items` (nom, avec la forme si deux items portent le même nom, D-110 ; forme pour l'unité). Un item inconnu, ou un catalogue pas encore chargé, s'affiche par son id. Machines et recettes viennent du rapport (`machineName`, `recipeName`, `name`, D-125) ; un nom `null` de machine ou de générateur s'écrit « <id> (absent des données du jeu) ». Le nombre de machines des titres de groupe et des répartitions est en `--app-font-mono`.
- **Production inconnue** (D-117) : un item extrait par un extracteur hors eau (`productionUnknown`) affiche « inconnue » dans Produit, un net préfixé « ≥ » (c'est un minimum) et jamais en couleur d'erreur (il pourrait ne pas être négatif) ; une note sous le tableau l'explique.
- **Position** : `formatPosition` (`shared/format/factory-format.ts`) convertit les centimètres de la sauvegarde en mètres arrondis, « x 1 234 m · y −3 456 m · z 12 m », avec le vrai signe moins (U+2212).
- **Pourcentages** : productivité et horloge sont des rapports (`formatRatio`, 1 = 100 %), une décimale au plus.
- **Électricité** : « Consommée » est la plage min–max du serveur (une seule valeur si les bornes sont égales, D-10), avec la puissance à l'horloge en dessous (D-116) ; « Écart » est signé, en erreur s'il est négatif, et dit « (moyenne) » quand la consommation est une plage ; plage et « (moyenne) » seulement si les bornes arrondies diffèrent. La note « Non mesurés, comptés à part : des machines (X MW à l’horloge), des générateurs (Y MW de capacité) » ne donne que des MW (le rapport n'a pas de nombre).
- **Zéro** : `formatRatio`, `formatMegawatts` et `formatSigned` n'écrivent jamais « -0 » ; la classe `negative` du bilan se calcule sur la valeur affichée (un net de −0,004 affiché « 0 » n'est pas rouge).
- **Focus** : après « Retirer la sauvegarde », le focus revient sur « Choisir une sauvegarde » ; à chaque navigation (hors la première), `App` focalise `<main tabindex="-1">` pour les lecteurs d'écran.
- **Cause absente** : le contrat annonce toujours `INPUT_MISSING` ou `OUTPUT_BLOCKED`, mais D-123 prévoit un extracteur à la sortie vide sans cause lisible : la page affiche « Aucune cause lisible » plutôt que de planter.
- Nombres en `var(--app-font-mono)`, jetons `--mat-sys-*` seuls, tableaux défilants focalisables au clavier.

## Tests

Un rapport d'exemple, `FACTORY_REPORT` (`testing/samples.ts`), couvre chaque cas (production inconnue, écart, groupes d'extracteurs et de recettes, non mesurées, sans recette, ignorés). `SaveState` est doublé par `fakeSaveState()` (`factory/test-helpers.ts`, des signals que le test pose) ; le fichier importe `vi` de `vitest` parce que `tsconfig.app.json` inclut tout `src/**/*.ts` hors `*.spec.ts`. Le texte lu d'un bandeau commence par « error », la ligature de son icône.

## Lecture de la sauvegarde

- `SaveState` (`shared/savegame/save-state.ts`, D-120) : signals `fileName`, `phase` (`idle` → `reading` → `computing` → `ready`, ou `error`), `snapshot`, `report` (`reportResource`, corps = relevé), `problem` (`read` : message de lecture ; `api` : `Problem` du back, D-36). `read(file)` remplace la sauvegarde précédente (fichier de plus de 500 Mo refusé avant lecture, réponse tardive d'une ancienne lecture ignorée) ; `clear()` revient à `idle`. Mémoire seule, rien dans `sessionStorage`.
- Lecture dans un Web Worker (`save-reader.worker.ts`, `tsconfig.worker.json`, `webWorkerTsConfig` d'`angular.json`), créé par la fabrique injectable `SAVE_READER_WORKER_FACTORY` (doublée dans les tests : jsdom n'a pas de `Worker`) et arrêté dès qu'il a répondu. `onmessageerror` est un échec de lecture ; une erreur du worker avant sa première réponse (script introuvable après un déploiement) donne « Le lecteur de sauvegarde n'a pas pu se charger. Rechargez la page. ». Il appelle `readSave` (`read-save.ts` : bibliothèque puis `extractSnapshot`, ne lève jamais) et répond le relevé ou `not-a-save` / `no-progression` / `failed`.
- La bibliothèque `@etothepii/satisfactory-file-parser` (4.1.2 exacte, CommonJS déclaré dans `allowedCommonJsDependencies`) n'est que dans le chunk du worker : `web.yml` le vérifie (`ParseSave`). Règles de l'extracteur : `docs/web/sauvegarde.md`, section « Extracteur ».
