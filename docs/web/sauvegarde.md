# Lecture de la sauvegarde (relevé d'usine, D-114)

À lire avant d'écrire ou de changer l'extracteur TypeScript du relevé (`shared/savegame/`).

Spike du 2026-11-30 (D-121, étape 0) sur une vraie partie (version de sauvegarde 60, build 517554, paliers 1 à 5), avec `@etothepii/satisfactory-file-parser` 4.1.2. Script jetable, non commité.

## Machines

- **Machines à recette** : `Build_ConstructorMk1_C`, `Build_SmelterMk1_C`, `Build_AssemblerMk1_C`, `Build_FoundryMk1_C` sur cette partie (107 machines). Recette : `mCurrentRecipe` (chemin de classe ; son dernier segment est l'id du catalogue). Une machine construite sans recette n'a pas de `mCurrentRecipe` (1 constructeur ici).
- **Extracteurs** : `Build_MinerMk1_C`, `Build_MinerMk2_C`, `Build_WaterPump_C`. `mExtractableResource` pointe vers le nœud (`BP_ResourceNode584`) ou le volume d'eau (`FGWaterVolume35_5`).
- **Ressource d'un extracteur** : le composant `<instance>.OutputInventory` porte `mAllowedItemDescriptors`, l'item extrait (`Desc_OreIron_C`…), présent même quand l'inventaire est vide. La **pureté** du nœud n'est nulle part (D-117).
- **Générateurs** : `Build_GeneratorCoal_C`, `Build_GeneratorBiomass_Automated_C`, `Build_GeneratorIntegratedBiomass_C` ; ils ont aussi une productivité mesurée.
- Les propriétés à leur valeur par défaut sont **absentes** : `mCurrentPotential` absent = horloge 1 (100 %), seuls 6 générateurs à charbon ont 2 (200 %).
- Position : `transform.translation` (x, y, z en centimètres).

## Productivité (D-116)

`mLastProductivityMeasurementProduceDuration / mLastProductivityMeasurementDuration`, fenêtre de 300 s. Sur les 107 machines à recette : 3 non mesurées (durée absente), 27 sous 5 %, 45 entre 5 et 95 %, 32 à 95 % et plus. `mLastProductivityMeasurementProduceDuration` absent avec une durée présente = 0.

## Inventaires

`mInputInventory` et `mOutputInventory` pointent vers des composants dont `mInventoryStacks` donne, par emplacement, l'item et `NumItems`. Sur les machines à l'arrêt, on voit les deux causes : entrée vide ou insuffisante pour un cycle (Biofuel sans biomasse, Iron Plate avec 1 lingot), ou sortie pleine (Wire à 500, Iron Rod et Cable à 200, avec l'entrée pleine).

## Fragments et Somersloops

`mInventoryPotential` pointe vers l'inventaire des emplacements d'amplification : 12 `Desc_CrystalShard_C` sur 6 machines (les générateurs à 200 %). Aucun Somersloop sur cette partie : leur lecture reste à vérifier sur une partie qui en a (point ouvert).

## Puissance

Le composant `mPowerInfo` porte `mTargetConsumption`, la consommation **à l'instant** de la sauvegarde (0,1 MW pour une machine à l'arrêt, 4 MW pour un constructeur qui tourne) : elle ne remplace pas la règle de D-116 (puissance à l'horloge × productivité). Les générateurs portent `mDynamicProductionCapacity` (150 MW pour un générateur à charbon à 200 %, 20 et 30 MW pour la biomasse). Les pompes de pipeline consomment (4 MW) sans être des machines à recette.
