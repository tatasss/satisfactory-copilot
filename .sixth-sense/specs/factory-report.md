# Spec — Tableau de bord des usines, PR back (feat/factory-report)

- Statut : **validée le 2026-11-30**
- Depuis `master` @ `eb24f62`. La branche porte aussi les décisions D-114 à D-124 et `docs/web/sauvegarde.md` (roundtable et spike du 2026-11-30).
- **Fonctionnalité** : `copilot-gamedata`, `copilot-application`, `copilot-app`, contrat OpenAPI. Revues Dylan Dog puis Opus à la fin.
- Hors de cette PR : tout `copilot-web` (PR front, D-121), le MCP (D-122 : pas de `schematicIds` ; pas d'outil qui lit l'usine).

## Objectif

Le back reçoit un **relevé d'usine** (D-114) et rend le tableau : bilan par item, machines arrêtées ou sous-utilisées avec leur cause, extracteurs, électricité, progression importée et éléments ignorés. `POST /api/plans` accepte la progression exacte (`schematicIds`, D-122).

## 1. Catalogue : extracteurs, générateurs et pompes (`copilot-gamedata`)

Le relevé nomme les machines par leur classe (`Build_MinerMk2_C`) ; le catalogue ne connaît aujourd'hui que les machines à recette et l'extracteur d'eau. Pour avoir leur **nom** (affichage) et leur **puissance nominale** (D-116, D-124), l'adaptateur charge aussi comme `Machine` (id, nom, `powerMW`), sans recette :
- `FGBuildableResourceExtractor` (foreuses, puits de pétrole) et `FGBuildableFrackingExtractor` (têtes de fracturation) : `mPowerConsumption` ;
- `FGBuildableGeneratorFuel`, `FGBuildableGeneratorNuclear`, `FGBuildableGeneratorGeoThermal` : `powerMW` = 0 (ils produisent ; leur capacité vient du relevé) ;
- `FGBuildablePipelinePump` : `mPowerConsumption`.

Les native classes exactes sont vérifiées sur les vrais `Docs` par une recherche ciblée (jamais une lecture entière du fichier) ; une classe absente est simplement non chargée. Aucun changement du domaine : `Machine` existe déjà, aucun code n'énumère `catalog.machines()` pour le solveur.

Fixture `docs-sample` (en-US et fr, UTF-16) : `Build_MinerMk1_C`, `Build_GeneratorCoal_C`, `Build_PipelinePump_C`.

## 2. Relevé d'usine (`copilot-application`, package `factory`)

Records neutres, en entrée du cas d'usage (le DTO REST en est la copie) :

```
FactorySnapshot(List<String> schematicIds, List<SnapshotMachine> machines)
SnapshotMachine(
  String kind,                 // PRODUCTION | EXTRACTION | GENERATION | CONSUMER (déduit par l'extracteur TS des propriétés présentes)
  String machineId,            // Build_ConstructorMk1_C
  String recipeId,             // PRODUCTION seulement, null = sans recette
  String resourceItemId,       // EXTRACTION seulement (mAllowedItemDescriptors), peut être null
  double clock,                // 1 = 100 % (mCurrentPotential absent → 1)
  Double productivity,         // null = non mesurée (D-116)
  Position position,           // x, y, z en centimètres, comme la sauvegarde
  List<Stack> inputs,          // contenu des emplacements d'entrée : itemId, count
  List<Stack> outputs,         // contenu des emplacements de sortie
  Double capacityMW,           // GENERATION : mDynamicProductionCapacity
  Double instantMW)            // CONSUMER : mTargetConsumption (pompes, D-124)
```

**Validation** (`FactorySnapshotValidator`, erreurs par champ, comme `PlanQueryValidator`) : listes non nulles, au plus 50 000 machines ; `kind` connu ; `clock` fini dans ]0 ; 2,5] ; `productivity` finie dans [0 ; 1,05], ramenée à 1 au-dessus de 1 (bruit de mesure) ; `count` ≥ 0 ; puissances finies ≥ 0. Un relevé invalide → 400 `invalid-request` avec les champs.

**Pas de validation des ids** contre le catalogue : un id inconnu est ignoré et compté (D-121).

## 3. Calcul du tableau (`FactoryReportUseCase`)

Seuil de sous-utilisation : productivité < 0,95 (constante nommée).

**Machines de production** (`kind` = PRODUCTION, recette et machine connues) :
- nominal = débits de la recette × `clock` ; réel = nominal × productivité (D-116) ;
- productivité null → comptée « non mesurée » par recette, hors bilan ;
- sans recette → comptée « sans recette » par machine ;
- recette inconnue du catalogue → ignorée, comptée par id.

**Extracteurs** (`kind` = EXTRACTION) : regroupés par (machine, ressource) avec leur nombre et le nombre d'arrêtés ou sous-utilisés. Extracteur d'eau (`Build_WaterPump_C`) : sa recette synthétique (D-09) donne son débit, il entre au bilan comme une machine de production. Autres extracteurs : production « inconnue » (D-117).

**Bloc 1, bilan par item** : pour chaque item, produit et consommé (/min, débit réel), net = produit − consommé, et `productionUnknown` vrai si un extracteur hors eau extrait cet item. Tri : net croissant (les items qui se vident en tête), puis par nom. Un item dont production et consommation sont nulles n'apparaît pas.

**Bloc 2, machines arrêtées ou sous-utilisées** : machines mesurées sous le seuil, groupées par recette (extracteurs : par machine et ressource). Par groupe : nombre, production perdue = Σ (nominal − réel) de `outputs[0]` (D-20) ; null pour un extracteur hors eau. Par machine : productivité, horloge, position, cause (D-123) :
- `INPUT_MISSING` et l'item, si une entrée de la recette a moins que sa quantité par cycle dans les emplacements d'entrée ;
- sinon `OUTPUT_BLOCKED` ;
- extracteur : `OUTPUT_BLOCKED` si sa sortie n'est pas vide, sinon pas de cause.

Tri des groupes : production perdue décroissante (null en fin), puis par nom.

**Bloc 3, électricité** :
- consommation d'une machine de production ou d'un extracteur = puissance à l'horloge × productivité, où la puissance à l'horloge est `PowerRange` de la recette (machine de production) ou `[powerMW, powerMW]` (extracteur), chaque borne × `clock`^`RecipeUsage.CLOCK_EXPONENT` (réutilisé du solveur, rendu accessible si besoin) ; non mesurée → puissance à l'horloge comptée à part ;
- consommateur (`CONSUMER`) : `instantMW` ;
- production = Σ `capacityMW` × productivité (non mesurée : capacité comptée à part) ;
- totaux : consommé [min, max] et moyen (D-10), puissance à l'horloge sans productivité, produit, capacité ; répartition de la consommation par machine et de la production par générateur ; écart = produit − consommé moyen.

**Progression** (D-122), sur les `schematicIds` connus du catalogue :
- `schematicIds` : ceux qui sont connus (à renvoyer tels quels à `POST /api/plans`) ;
- résumé : palier le plus haut dont au moins un jalon est acheté, nombre de jalons achetés et total de ce palier ; nombre de recherches du MAM achetées ;
- `alternateRecipeIds` : recettes des schematics `ALTERNATE` achetés, à cocher (D-122).

**Ignorés** : recettes inconnues (id, nombre), machines inconnues du catalogue (id, nombre), schematics inconnus (nombre), machines sans recette (nombre). Jamais d'échec du calcul pour ces cas.

## 4. Progression exacte dans `PlanQuery` (D-122)

- `PlanQuery` gagne `List<String> schematicIds` (facultatif ; constructeurs existants conservés pour le MCP).
- `PlanQueryValidator` : `schematicIds` présent avec `tier` ou `mamResearchIds` → erreur de champ « deux sources de progression » ; ids inconnus ignorés en silence (le tableau les a déjà comptés, D-122).
- `PlanningUseCase` : `schematicIds` présent → `new Progression(ids connus)` au lieu de `upToTier` + MAM ; `alternateRecipeIds` inchangé.

## 5. REST (`copilot-app`)

- `POST /api/factory-reports` : `FactorySnapshotDto` → `FactoryReportDto`, 200 ; 400 `invalid-request` (champs) ; taille du corps bornée (16 Mo, soit 50 000 machines d'environ 300 octets ; au-delà 413 ; nginx laisse passer 17 Mo).
- Le rapport porte les noms des machines et des recettes, dans la langue du catalogue (null si l'id est inconnu) : décision de revue.
- `PlanRequestDto` gagne `schematicIds`.
- DTO en ids et nombres bruts, sans noms (le front les a par `CatalogState`), sauf les machines sans recette hors catalogue (id seul aussi).
- `OpenApiContractTest -Dopenapi.write=true` régénère `openapi.json`.

## Tests (TDD)

- `copilot-gamedata` : la fixture charge `Build_MinerMk1_C` (nom, puissance), `Build_GeneratorCoal_C` (puissance 0), `Build_PipelinePump_C` ; `RealGameDataTest` : les foreuses Mk1 à Mk3, le générateur à charbon et la pompe sont chargés.
- `copilot-application`, `FactoryReportUseCaseTest` sur le catalogue de la fixture : bilan d'une machine à 100 %, à 50 % de productivité, surcadencée ; machine non mesurée hors bilan ; sans recette ; recette et machine inconnues comptées ; extracteur d'eau au bilan, foreuse en production inconnue ; cause « manque d'entrée » (avec l'item) et « sortie bloquée » ; production perdue ; tri du bilan et des groupes ; électricité (loi de l'horloge, machine variable du Converter, pompe instantanée, générateur × productivité, écart) ; progression (palier à moitié, MAM, alternatives) ; schematic inconnu compté.
- `FactorySnapshotValidatorTest` : chaque refus, et la productivité ramenée à 1.
- `PlanQueryValidatorTest` / `PlanningUseCaseTest` : `schematicIds` seul ; avec `tier` ou `mamResearchIds` → 400 ; id inconnu ignoré ; alternative d'un schematic acheté inactive tant qu'elle n'est pas cochée.
- `copilot-app` : contrôleur (200, 400 par champ, 413), contrat OpenAPI.
- Pas de test sur une vraie sauvegarde dans le back (le `.sav` n'y entre jamais) ; un relevé JSON écrit à la main, tiré du spike, sert de cas de bout en bout.

## Documentation

- `docs/app/` : `POST /api/factory-reports` si la règle du module le demande, renvoi depuis `copilot-app/CLAUDE.md`.
- `copilot-gamedata/CLAUDE.md` : les machines sans recette chargées.
- Points ouverts : Somersloops (déjà noté), carburant des générateurs (noté).
