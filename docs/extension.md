# Préparer l'extension du jeu

Pistes notées le 2026-11-30, rien n'est implémenté. Le point 1 est tranché par D-114 et D-122 (roundtable du tableau de bord des usines). D'après l'annonce, l'extension ajoute une couche souterraine (nouvelles ressources, nouvelles machines) sans changer le jeu actuel.

## 1. Importer la progression depuis la sauvegarde

**But** : déposer un `.sav` et retrouver dans le planificateur le palier, les recherches du MAM et les alternatives déjà débloqués, cochés tout seuls. Plus rien à recocher à la main, utile dès le début de l'extension, quand on débloque vite.

**Faisabilité vérifiée le 2026-11-30**, sur une copie de « prise d'otage baba_autosave_0.sav » (version de sauvegarde 60, build 517554, 20 h 39 de jeu) :
- Bibliothèque : `@etothepii/satisfactory-file-parser` 4.1.2 (npm, MIT, TypeScript, dépendance `pako`, 13 Mo installée). `Parser.ParseSave(nom, ArrayBuffer)` lit les 11 982 objets en 0,3 s, sans erreur.
- Progression : l'objet `BP_SchematicManager_C`, propriété `mPurchasedSchematics` (liste de chemins de classe). Sur cette partie : 95 schematics, paliers 1 à 5, 58 recherches du MAM, 6 alternatives. Les noms de classe (`Schematic_5-1_C`, `Research_Sulfur_0_C`…) sont les `SchematicId` du catalogue : aucune table de correspondance.
- Phase du projet : `mCurrentGamePhase` du gestionnaire de phases (ici `GP_Project_Assembly_Phase_1`).

**Pistes de conception** :
- Lecture côté client (`copilot-web`) : le fichier ne quitte pas le navigateur, et la bibliothèque est en TypeScript. Le serveur n'a rien à apprendre.
- Correspondance avec le formulaire : le palier le plus haut acheté donne `tier` ; les `Research_…` proposés (`GET /api/mam-research`) donnent `mamResearchIds` ; les recettes des schematics `ALTERNATE` achetés donnent `alternateRecipeIds`. Un schematic inconnu du catalogue (version du jeu plus récente) est ignoré et compté dans un message.
- Questions ouvertes : un palier acheté à moitié (les jalons d'un palier s'achètent un par un) ; remplacer ou fusionner avec les cases déjà cochées ; poids de la bibliothèque dans le bundle (chargement paresseux, comme le graphe).

## 2. Le jour de la sortie

À faire dans cet ordre, sur les nouveaux `Docs/*.json` :
1. **Maxima de la carte** : `DocsDirectoryCatalogSource.requireMapMaxima` refuse de charger un catalogue dont une source libre n'a pas de maximum. Les nouvelles ressources souterraines empêcheront donc le back et le MCP de démarrer, avec un message qui les nomme. Ajouter leur maximum à `copilot-gamedata/src/main/resources/map-maxima.json` (relevé du wiki, toutes les ressources à 250 %, comme D-08b).
2. **Tests sur les vraies données** : `RealGameDataTest`, `RealGameSolverTest`, `RealGameLimitsTest` (balayage de tous les items à 1e6, D-75) et `RealGameMamResearchTest`, avec `SATISFACTORY_DOCS_DIR`. Ce dernier signale une recherche tombée dans « Autres » : ajouter le nouvel arbre à `MamTree`, avec ses noms français et anglais (D-96). Les deux sentinelles du presolve d'ojAlgo de `RealGameSolverTest` (cristal de quartz et ciment, qui comptent `ProductionPlanner.PRESOLVE_RETRIES`) dépendent des données au bit près : un échec après la mise à jour du jeu ne dit pas qu'ojAlgo a changé. Rejouer le balayage de [points-ouverts/solveur.md](points-ouverts/solveur.md) avant de retirer la reprise sans presolve ; un catalogue agrandi peut aussi faire choisir à ojAlgo le simplexe révisé, où le faux UNBOUNDED reste possible.
3. **Nouvelles machines** : vérifier leur puissance (fixe ou variable, T4) et la règle d'horloge, puis la fixture si une forme nouvelle apparaît (`copilot-gamedata` `docs-sample`).
4. **Format de sauvegarde** (si le point 1 est fait) : attendre la version de la bibliothèque qui lit la nouvelle version de sauvegarde avant de mettre à jour la dépendance.
5. **Tableau de bord des usines** (si D-121 est livré) : relancer le spike de D-121 sur une sauvegarde de l'extension (nouvelles classes de machines, ressources souterraines) ; les éléments inconnus du catalogue sont ignorés et comptés, rien ne doit échouer.
