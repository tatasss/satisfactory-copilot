# Spec — Étape 2 : enrichissement du domaine pour le solveur (D-15, étape 2)

- Statut : **validée le 2026-11-21**
- Branche : `feat/domain-enrichment` (depuis `master` @ `f270c39`, PR #1 mergée)
- Spec précédente : `.sixth-sense/specs/etape-1-robustesse.md`
- Sources : `CONTEXT.md` (D-04 révisé, D-05 à D-07, D-09, D-10, D-15, R-04, R-05), hors-périmètres des addenda 1 à 3 de l'étape 1, relevé des données réelles du 2026-11-21

## Objectif

Donner au `GameCatalog` tout ce dont `copilot-solver` aura besoin et que l'étape 1 a identifié comme manquant. Il y a cinq manques :

1. Savoir quels items sont des **ressources brutes** (D-09).
2. Savoir quels items sont **sinkables** (D-04).
3. Connaître la **puissance [min, max] de chaque recette** (D-10).
4. Connaître les **schematics et leurs déblocages**, pour la progression (D-05 à D-07).
5. Disposer de la **recette synthétique de l'eau** (D-09).

Le décodage des Docs.json passe d'abord à des **records Jackson**, pour absorber ces nouveaux champs sans multiplier les gardes écrites à la main.

## Décisions prises (2026-11-21)

| ID | Décision |
|----|----------|
| S2-1 | Le décodage se fait par **records Jackson**, un par classe du jeu. La validation de forme (champ requis, type, monde fermé) a lieu au décodage. Le mapping vers le domaine travaille sur des records déjà valides. |
| S2-2 | **`Item.sinkable` = solide ET `mResourceSinkPoints` > 0.** Cette règle corrige la révision de D-04, qui disait « radioactif ⇒ non sinkable » : les données la contredisent, puisque l'uranium, les cellules et les barres de combustible ont des points. |
| S2-3 | **`Recipe.alternate`** garde sa sémantique actuelle : la recette est débloquée par un schematic `EST_Alternate`, ce qui donne 109 recettes. En plus, la recette porte sa **provenance** : l'ensemble des schematics qui la débloquent. |
| S2-4 | Un **Schematic** porte un id, un nom, un type (monde fermé de 8 valeurs), un palier, les recettes débloquées et un drapeau d'événement (FICSMAS). Les dépendances et les coûts sont reportés. |

## Relevé des données réelles (en-US.json, 2026-11-21)

- **Ressources brutes** (`FGResourceDescriptor`, 13 au total) :
  - liquides : pétrole, eau ;
  - gaz : azote ;
  - solides : fer, charbon, cuivre, calcaire, quartz, SAM, bauxite, or, soufre, uranium.
- **Sinkable selon S2-2** :
  - Les 14 fluides ont des points (eau : 5) mais **aucun n'est sinkable**.
  - Les solides à 0 point ou sans le champ ne sont pas sinkables : déchets nucléaires et de plutonium, cellules et pastilles de plutonium, uranium non fissile, ficsonium et ses barres, power slugs et éclats, pièces de créatures, baies, noix, champignons, protéine alien, cartouches FICSMAS, WAT1 et WAT2.
- **Puissance variable** :
  - 3 machines à puissance variable : Hadron Collider, Converter et Quantum Encoder, toutes avec `mPowerConsumption = 0`.
  - 43 recettes y sont produites. Elles ont toutes `mVariablePowerConsumptionConstant` et `Factor`, avec quatre paires de valeurs : (100, 300), (250, 500), (0, 2000), (500, 1000).
  - Les recettes des machines **fixes** ont (0, 1). Il y a 2 anomalies, `Recipe_SpaceElevatorPart_10_C` (Blender) et `_11_C` (Manufacturer), qui ont (500, 1000) : ces valeurs sont **ignorées**, et c'est la puissance de la machine qui fait foi.
- **Extracteur d'eau** : `FGBuildableWaterPump` contient 1 classe, `Build_WaterPump_C`. Elle consomme 20 MW, avec `mExtractCycleTime` = 1 s, `mItemsPerCycle` = 2000 L (soit 2 m³, donc **120 m³/min**) et `mAllowedResources` = `Desc_Water_C` uniquement.
- **Schematics** (574 au total) :
  - `mType` prend 8 valeurs : Custom 93, Tutorial 6, ResourceSink 173, MAM 120, Milestone 42, HardDrive 1, Customization 30, Alternate 109.
  - `mTechTier` va de 0 à 9.
  - `mRelevantEvents` vaut `(EV_Christmas)` sur 17 schematics et est vide sur les autres.
  - Les entrées de `mUnlocks` relèvent de **23 classes**. Seules `BP_UnlockRecipe_C` (399) et `BP_UnlockBlueprints_C` (1) portent `mRecipes`.
- **Déblocages** :
  - Les 291 recettes automatisées sont **toutes** débloquées par au moins un schematic.
  - 15 d'entre elles ne le sont que par un schematic FICSMAS (cannes en sucre, feux d'artifice, boules de Noël…).
  - 109 sont débloquées par un schematic `EST_Alternate`.
  - 110 sont nommées `Recipe_Alternate_*`, dont 4 débloquées par la MAM ou Custom. Par ailleurs, 3 recettes accompagnent un disque dur sans porter ce nom : Packaged/Unpackage Turbofuel et Pure Aluminum Ingot.

## Tranches

Chaque tranche est livrable et testable seule, conformément à R-05. L'ordre compte : T1 conditionne le reste.

### T1 — Décodage par records, sans changement de comportement

| # | Comportement |
|---|--------------|
| E-01 | Chaque classe lue est décodée vers un record : item, machine fixe, machine variable, recette, schematic, entrée de déblocage. Les champs requis selon le relevé sont déclarés requis, et un type inattendu (tableau ou objet à la place d'une chaîne) est rejeté par Jackson. |
| E-02 | Les ~134 tests existants passent **sans modification de leurs assertions**, à l'exception du texte exact des messages d'erreur (voir E-03). On ne touche qu'au branchement des tests : décodage d'un côté, mapping de l'autre. |
| E-03 | Une erreur de décodage reste une `GameDataFormatException`. Son message contient le **fichier** et le **chemin JSON** (par exemple `fr.json: [3].Classes[12].mDisplayName`), ce qui ferme la limite « erreur du fichier localisé non nommée » de l'étape 1. |
| E-04 | La validation des classes requises se fait en dehors de `map()`. Les tests de mapping construisent leurs records directement, sans les substituts du helper `Docs`. Les tests de décodage continuent d'écrire du JSON. |

### T2 — Ressources brutes et sinkable

| # | Comportement |
|---|--------------|
| E-05 | `Item.rawResource` est vrai si et seulement si l'item vient de `FGResourceDescriptor` (13 dans les données réelles). `GameCatalog.rawResources()` les liste. |
| E-06 | `Item.sinkable` = forme `SOLID` et `sinkPoints` > 0 (S2-2). |
| E-07 | `CONTEXT.md` est corrigé : la révision de D-04 et le glossaire (« sinkable ») suivent S2-2, et D-09 renvoie à E-05. |

### T3 — Schematics et déblocages (implémentée)

| # | Comportement |
|---|--------------|
| E-08 | Le domaine gagne `SchematicId`, `SchematicType` (8 valeurs) et `Schematic` (id, nom, type, palier de 0 à 9, recettes débloquées, `event`). `GameCatalog` les indexe et vérifie que chaque recette débloquée existe dans le catalogue. Une recette manuelle débloquée n'est pas reprise. |
| E-09 | **Monde fermé sur `mType`** : une valeur hors des 8 connues → `GameDataFormatException` qui nomme le schematic et la valeur. |
| E-10 | **Monde fermé sur la `Class` des entrées de déblocage** : `BP_UnlockRecipe_C` et `BP_UnlockBlueprints_C` **exigent** `mRecipes`. Les 21 autres classes connues sont ignorées. Une classe inconnue → `GameDataFormatException`. |
| E-11 | `Recipe.unlockedBy()` renvoie les schematics qui débloquent la recette (provenance, S2-3). `Recipe.alternate` = au moins un de ces schematics est de type `ALTERNATE`. |
| E-12 | **Invariant de déblocage**, dans l'adaptateur : toute recette automatisée **lue du jeu** doit être débloquée par au moins un schematic, sinon `GameDataFormatException`. Les recettes synthétiques (T5) en sont exemptées. Cet invariant détecte une perte **partielle** des déblocages, ce que les gardes B-24 et B-24b de l'étape 1 ne font pas. Ces deux gardes restent en place. |
| E-13 | `Schematic.event` est vrai si `mRelevantEvents` n'est pas vide (17 schematics FICSMAS). Le domaine ne filtre rien : c'est la progression (D-07) qui décidera de les exclure par défaut (R-04). |

### T3b — Schematics accordés par d'autres schematics (addendum, revue de T3, 2026-11-21 — implémenté)

- Statut : **validé le 2026-11-21**
- Origine : second avis Opus sur T3, vérifié sur les données réelles. E-10 ignorait la classe `BP_UnlockSchematic_C`, alors qu'elle porte **130 liens** du type « ce schematic en accorde un autre », tous vers des schematics `EST_Custom` cachés.
  - Exemple : `Schematic_9-1_C` (palier 9) accorde `Schematic_9-1-1_C`, qui porte les 19 recettes du Converter.
  - Sans ces liens, cocher une milestone ne donne pas ses recettes cachées, et R-04 reste insoluble.
- Décision : les accords entrent dans T3 avant son commit. La provenance reste stockée des deux côtés, et `GameCatalog` en vérifie la cohérence.

| # | Comportement |
|---|--------------|
| E-21 | `BP_UnlockSchematic_C` forme une troisième famille de classes de déblocage, à côté des classes qui débloquent des recettes et des classes ignorées. Elle **exige** `mSchematics`, une liste Unreal. Sur les données réelles, les 44 entrées l'ont. |
| E-22 | Monde fermé sur les cibles : chaque nom de `mSchematics` doit être un `ClassName` de `FGSchematic`, sinon `GameDataFormatException` qui nomme le schematic et la cible. |
| E-23 | `Schematic.grantedSchematics` (`Set<SchematicId>`). `GameCatalog` vérifie que chaque cible existe. |
| E-24 | `RealGameDataTest` vérifie trois choses : il y a 130 liens d'accord ; `Schematic_9-1_C` accorde `Schematic_9-1-1_C` ; ce dernier débloque les 19 recettes du Converter. |

Notes de la revue de T3b (non bloquantes, pour la PR) :
- les cibles en double dans `mSchematics` sont fusionnées sans bruit ;
- un `mSchematics` porté par une classe qui n'accorde pas de schematics, ou un `mRecipes` porté par `BP_UnlockSchematic_C`, est ignoré. Aucun cas dans les données réelles.

Hors périmètre : calculer la fermeture transitive des accords et les « recettes disponibles » pour une progression. C'est le rôle de la couche progression (D-07), et le domaine fournit les données. Les schematics accordés au démarrage, comme `Schematic_StartingRecipes_C` qu'aucun schematic n'accorde, seront traités par la progression.

### T4 — Puissance par recette (implémentée)

| # | Comportement |
|---|--------------|
| E-14 | `Recipe.power()` renvoie un `PowerRange(minMW, maxMW)`, avec `average()` = (min + max) / 2. Le domaine valide : valeurs finies, ≥ 0, min ≤ max. |
| E-15 | Pour une machine fixe, l'intervalle vaut [puissance de la machine, puissance de la machine], et les champs variables de la recette sont ignorés (cas des 2 anomalies du relevé). |
| E-16 | Pour une machine variable, l'intervalle vaut [constant, constant + factor], et ces deux champs sont **requis**. `Machine.powerMW` reste la puissance nominale du jeu (0 pour ces machines). |

### T5 — Recette synthétique de l'eau (implémentée)

| # | Comportement |
|---|--------------|
| E-17 | `FGBuildableWaterPump` devient une classe native requise. `Build_WaterPump_C` devient une `Machine` fixe (« Water Extractor », 20 MW). |
| E-18 | Le loader génère une recette synthétique `Synthetic_WaterExtraction_C`. Elle produit `Desc_Water_C`, avec mItemsPerCycle / 1000 m³ par cycle de `mExtractCycleTime` s, soit 120 m³/min avec les données réelles. Elle est produite dans `Build_WaterPump_C`, sans ingrédient, non alternative, avec la puissance [20, 20]. **Révisé (revue de T3)** : sa provenance est celle de l'extracteur. `unlockedBy` = les schematics qui débloquent la recette de construction de l'extracteur (`Schematic_3-1_C` dans les données réelles), et ces schematics la listent aussi dans `unlockedRecipes`, pour la cohérence vérifiée par `GameCatalog`. Elle est construite **après** les gardes E-12, B-24 et B-24b, ou exclue d'elles, puisqu'elle ne vient pas du jeu. **Règle pour trouver la recette de construction (décision du 2026-11-21)** : la recette `FGRecipe` dont `mProduct` contient le descripteur du bâtiment, c'est-à-dire `Build_X_C` → `Desc_X_C` selon la convention du jeu (réel : `Recipe_WaterPump_C`, fabriquée au build gun). Si aucune recette ne correspond, ou plusieurs, ou si aucun schematic ne la débloque, c'est une `GameDataFormatException`. `synthetic` est un booléen de `Recipe`, et le domaine refuse qu'une recette soit à la fois synthétique et alternative. |
| E-19 | Si `mAllowedResources` ne vaut pas exactement `Desc_Water_C`, c'est une `GameDataFormatException` : un patch qui rendrait l'extracteur multi-ressource doit être vu. |
| E-20 | La recette synthétique est **marquée comme telle** (`Recipe.synthetic()`), pour que l'affichage et la progression puissent la reconnaître. |

## Vérification de fin

- `./mvnw verify` est vert.
- `RealGameDataTest` est **exécuté** et vérifie en plus :
  - 13 ressources brutes ;
  - aucun fluide sinkable ;
  - 109 alternatives ;
  - les 43 recettes à puissance variable ont un intervalle non dégénéré (max > min) ;
  - l'eau synthétique donne 120 m³/min ;
  - toutes les recettes automatisées lues du jeu sont débloquées ;
  - 574 schematics.
- `CLAUDE.md` est mis à jour : décodage par records, nouveaux attributs, fin de la mention « Variable-power machines currently have powerMW = 0… not modeled yet ».
- Revue de code, commit sur `feat/domain-enrichment`, puis PR, conformément à `CLAUDE.md`.

## Hors périmètre

- **Le preset « tout jusqu'au palier N » et la progression elle-même** (D-07). Ils appartiennent à la couche progression ou solveur. Le domaine fournit seulement le palier, le type et le drapeau `event`.
- Les **dépendances** entre schematics et les **coûts** (S2-4).
- L'extraction des minerais, du pétrole et des gaz (foreuses, puits, fracking) : ce sont des sources sans coût selon D-09. L'extraction réelle viendra de la sauvegarde (D-08).
- `copilot-savegame`, `copilot-solver`, la table des maxima de la carte (D-08b).
- La puissance réelle en sous-cadençage (exposant ≈ 1,32, voir D-11) : c'est l'affaire du solveur.
- Le message redondant `GameCatalog: Inconsistent catalog: […]`, sauf si T3 touche ce code de toute façon.

## Notes de revue de T1 pour les tranches suivantes (à valider en abordant chaque tranche)

- **T2** : `DocsItem` ne porte pas sa classe native. E-05 aura besoin de savoir quels items viennent de `FGResourceDescriptor`, via un composant hors JSON ou un ensemble `rawResourceNames` dans `DecodedDocs`. Il faudrait aussi une garde globale contre un `mResourceSinkPoints` renommé (« aucun solide n'a de points » = changement de format), sans quoi `sinkable` deviendrait faux partout sans bruit.
- **T3** : le décodeur écarte les recettes manuelles sans en garder trace. Le mapping ne peut donc pas distinguer un déblocage qui pointe vers une recette manuelle (légitime) d'un déblocage qui pointe vers une recette inexistante. Il faut ajouter à `DecodedDocs` les noms des recettes manuelles, pour fermer le monde des cibles de déblocage. Le monde fermé sur la `Class` des entrées de déblocage se fait par un champ `Class` requis dans `DocsUnlock`, validé dans le décodeur. Pas de `@JsonTypeInfo`.
- **T4** : la vérification « champs de puissance variable requis » se fait dans le décodeur, après la lecture de `Header`, en lui passant séparément les noms des machines variables.
- **T5 (revue de T2)** : les **sources libres** du solveur sont les ressources brutes **qui ne sont produites par aucune recette synthétique**, c'est-à-dire toutes sauf l'eau. Il faut une requête `GameCatalog` pour les obtenir, fondée sur `Recipe.synthetic()` (E-20). R-07 (« chaque ressource brute figure dans la table des maxima de la carte ») porte sur cet ensemble, pas sur `rawResources()`, puisque l'eau n'a pas de maximum de carte.
- **T5 (revue de T4)** : E-18 ne dit pas **comment trouver** la recette de construction de l'extracteur. Les recettes manuelles sont écartées sans que leur `mProduct` soit lu, et ce produit est `Desc_WaterPump_C`, un descripteur de bâtiment, pas `Build_WaterPump_C`. Il faut une règle explicite et une garde : aucun schematic trouvé ⇒ `GameDataFormatException`, sans quoi l'eau deviendrait inatteignable en silence. Second point : ajouter un booléen `synthetic` à côté d'`alternate` crée deux booléens positionnels voisins faciles à inverser, et autorise l'état invalide synthétique + alternative. À trancher en abordant T5.
- **T5** : l'extracteur d'eau a son propre record (par exemple `DocsWaterPump`) dans `DecodedDocs`, séparé de `fixedMachines`.
