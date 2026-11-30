# Spec — Tableau de bord des usines, PR front (feat/factory-dashboard-web)

- Statut : **validée le 2026-11-30**
- Depuis `master` @ `75a35d1` (PR back #47 mergée : `POST /api/factory-reports`, `schematicIds` dans `POST /api/plans`).
- **Fonctionnalité** : `copilot-web` seulement, plus `web.yml` et la doc. Revues Dylan Dog puis Opus à la fin.
- Décisions : D-114 à D-125. Forme de la sauvegarde : `docs/web/sauvegarde.md`.

## Objectif

Déposer un `.sav` et voir, sans saisie, l'écran « Mon usine » (trois blocs, D-115) ; importer la progression de la même sauvegarde dans le planificateur (D-122). Le fichier ne quitte pas le navigateur : seul le relevé d'usine part au back (D-114).

## Constat dans le client

Le planificateur **n'a pas de choix du palier** : il n'envoie jamais `tier`, donc le serveur prend le palier 9 (tout le jeu hors MAM). La progression saisie, ce sont les cases du MAM (`mamResearchIds`) et les alternatives (switch + chips, D-34). L'import (D-122) remplace donc **la section « Recherches du MAM »** par un résumé, pas un palier.

## 1. Lecture de la sauvegarde (`shared/savegame/`)

- **Dépendance** : `@etothepii/satisfactory-file-parser` **4.1.2 épinglée exacte** (MIT, dépendance `pako`).
- **Dans un Web Worker** (`save-reader.worker.ts`, créé avec `new Worker(new URL(…), { type: 'module' })`) : le worker lit le fichier (`ArrayBuffer` transféré), lance `Parser.ParseSave`, extrait le relevé et ne renvoie que lui. La page ne gèle pas pendant la lecture d'une grosse sauvegarde (0,3 s pour 11 982 objets sous Node, plusieurs secondes en fin de partie), et la bibliothèque ne sort jamais du chunk du worker.
- **Extracteur** (`extract-snapshot.ts`, fonction pure, testée sans la bibliothèque) : des objets lus → `FactorySnapshotDto`, d'après `docs/web/sauvegarde.md` :
  - `schematicIds` : dernier segment des chemins de `BP_SchematicManager_C.mPurchasedSchematics` ;
  - `kind` : `PRODUCTION` si l'objet a `mCurrentRecipe` ou `mInputInventory` (une machine sans recette a ses inventaires, pas de recette) ; `EXTRACTION` s'il a `mExtractableResource` ; `GENERATION` s'il a `mFuelInventory` ou `mDynamicProductionCapacity` dans son `mPowerInfo` ; `CONSUMER` sinon, s'il a un `mPowerInfo` qui porte `mTargetConsumption` ; un autre objet n'est pas une machine ;
  - `machineId` : dernier segment de `typePath` ; `recipeId` : dernier segment de `mCurrentRecipe` ; `resourceItemId` : premier `mAllowedItemDescriptors` du composant `<instance>.OutputInventory` ;
  - `clock` : `mCurrentPotential`, 1 s'il est absent ; `productivity` : `mLastProductivityMeasurementProduceDuration / mLastProductivityMeasurementDuration` (numérateur absent = 0), null si la durée est absente ou nulle ;
  - `position` : `transform.translation` (cm) ; `inputs` / `outputs` : piles non vides de `mInputInventory` / `mOutputInventory` (item = dernier segment, `NumItems`) ;
  - `capacityMW` : `mDynamicProductionCapacity` ; `instantMW` : `mTargetConsumption`.
- **Erreurs** (messages en français, bandeau `role="alert"`) : fichier qui n'est pas une sauvegarde ou que la bibliothèque ne lit pas (« Ce fichier n'est pas une sauvegarde lisible de Satisfactory. ») ; sauvegarde sans gestionnaire de schematics (« … ne contient pas de progression ») ; échec du worker. Un fichier de plus de 500 Mo est refusé avant lecture.

## 2. État partagé `SaveState` (`shared/savegame/save-state.ts`, D-120)

Signals seuls : `fileName`, `phase` (`idle` | `reading` | `computing` | `ready` | `error`), `snapshot`, `report` (`reportResource` généré, corps = relevé), `problem` (erreur de lecture ou `Problem` du back, D-36 : 400, 413, 500/réseau). `read(file: File)` remplace la sauvegarde précédente ; `clear()`. Mémoire seule, rien dans `sessionStorage` (D-120). `shared/` n'importe ni `factory/` ni `planner/`.

## 3. Écran « Mon usine » (`factory/`, route `/usine`, lazy, D-120)

- **Barre du haut** : deux liens de navigation, « Planificateur » (`/`) et « Mon usine » (`/usine`), `routerLinkActive` et `aria-current="page"`. La route ne finit pas par un segment avec un point (nginx, D-57).
- **Dépôt** (`save-drop`) : bouton « Choisir une sauvegarde » (`<input type="file" accept=".sav">`) et glisser-déposer sur la zone ; affiche le nom du fichier, l'état (« Lecture de la sauvegarde… », « Calcul du tableau… ») dans une région `role="status"`. Rappel sous le bouton : « Le fichier reste sur votre ordinateur ; seul le relevé des machines est envoyé. » et le dossier usuel des sauvegardes (`%LOCALAPPDATA%\FactoryGame\Saved\SaveGames`).
- **Bloc 1, bilan par item** (`balance-table`) : tableau Material, colonnes Item (nom via `CatalogState`), Produit /min, Consommé /min, Net /min ; net négatif en `--mat-sys-error`, ordre du serveur ; production inconnue affichée « inconnue » avec une note (« pureté des nœuds non lue », D-117).
- **Bloc 2, machines arrêtées ou sous-utilisées** (`underused-list`) : un panneau d'expansion par groupe (« 3 × Constructeur — Plaque de fer », production perdue « −12 /min de Plaque de fer ») ; déplié : une ligne par machine avec productivité %, horloge %, cause (« En manque d'entrée : Lingot de fer », « Sortie bloquée ») et position en mètres (« x 1 234 m · y −3 456 m · z 12 m »). Les machines non mesurées et sans recette en une ligne sous le bloc.
- **Extracteurs** (dans le bloc 2, en tête) : « 8 × Foreuse Mk.2 — Minerai de fer, dont 3 sous-utilisées ».
- **Bloc 3, électricité** (`power-summary`) : cartes « Produite », « Consommée », « Écart » (négatif en erreur), puis répartition par générateur et par machine ; plage min–max pour les machines variables (D-10) ; note « carburant des générateurs non compté dans le bilan » (D-124).
- **Ignorés** : une ligne discrète en bas (« 2 recettes et 1 machine inconnues du catalogue ignorées »), dépliable avec les ids.
- Nombres en `var(--app-font-mono)` via `shared/format/` ; jetons `--mat-sys-*` seuls ; AXE et WCAG AA.

## 4. Import de la progression dans le planificateur (D-122)

- Le modèle du panneau Objectif gagne `schematicIds: string[] | null` (null = saisie à la main).
- Section « Recherches du MAM » : bouton « Importer depuis une sauvegarde ». Si `SaveState` a déjà un rapport, l'import est immédiat ; sinon le bouton ouvre le sélecteur de fichier, et l'import se fait quand le rapport arrive.
- **Import** : `schematicIds` = `report.progress.schematicIds` ; `mamResearchIds` vidé ; switch des alternatives activé et `report.progress.alternateRecipeIds` **ajoutées** aux chips cochées, sans rien décocher.
- **Résumé** à la place des cases : « Progression de « partie.sav » : palier 5 (2 jalons sur 4), 58 recherches du MAM » (`highestTier`, `milestonesBought`, `milestonesTotal`, `mamResearchCount`) et bouton « Saisir à la main » (`schematicIds` = null, cases vides).
- **Requête** : `schematicIds` part quand il n'est pas null, et alors jamais `mamResearchIds`. Une erreur 400 sur `schematicIds` s'affiche dans le bandeau.
- « Réinitialiser » revient à la saisie à la main. `pending-plan` (D-103) garde `schematicIds` ; la restauration vérifie sa forme (`isStrings` ou null), comme les autres champs.

## 5. CI et bundle

- `web.yml` : nouvelle vérification que la bibliothèque (repérée par une chaîne propre, par exemple `ParseSave`) n'est que dans le chunk du worker, ni dans le bundle initial ni dans celui du planificateur, comme pour Foblex (D-92).
- Budgets d'`angular.json` inchangés (le worker n'est pas dans le bundle initial).

## Tests (Vitest, TestBed, harnesses Material)

- `extract-snapshot` : sur des objets écrits à la main dans la forme de `docs/web/sauvegarde.md` : chaque `kind`, horloge absente = 1, productivité non mesurée, numérateur absent = 0, ressource d'un extracteur, piles vides ignorées, schematics, objet qui n'est pas une machine.
- `SaveState` : lecture réussie (worker doublé), erreurs de lecture, 400/413/500 du back, nouvelle lecture qui remplace.
- `factory-page` et ses composants : états vide / lecture / prêt / erreur, chaque bloc sur un rapport d'exemple (`testing/samples.ts`), cause et position formatées, production inconnue, écart négatif.
- `top-bar` : liens et lien actif.
- Panneau Objectif : import avec rapport présent, import qui ouvre le sélecteur, alternatives ajoutées sans décocher, résumé, « Saisir à la main », requête avec `schematicIds` sans `mamResearchIds`, « Réinitialiser », `pending-plan` avec `schematicIds`.
- Pas de `.sav` dans le dépôt ; vérification manuelle sur une vraie sauvegarde (`ng serve` + back), consignée dans la PR.

## Documentation

- `docs/web/tableau-de-bord.md` : écran, `SaveState`, worker, import ; renvoi d'une ligne depuis `copilot-web/CLAUDE.md`.
- `docs/web/sauvegarde.md` : les règles de l'extracteur (section 1).
- `docs/web/mam.md` : la section remplacée par le résumé après import.

## Choix à valider

1. **Web Worker** pour la lecture (plutôt que le fil principal) : la page ne gèle pas, et la bibliothèque reste isolée.
2. **Import sur demande** dans le planificateur (bouton), jamais automatique au dépôt d'une sauvegarde sur « Mon usine ».
3. **Sélecteur de fichier aussi dans le planificateur**, pour importer la progression sans passer par « Mon usine ».
4. Règle de déduction du `kind` (section 1).
