# Spec — Robustesse de l'adaptateur `copilot-gamedata` (D-15, étape 1)

- Statut : **validée le 2026-11-21 — implémentée (B-01 à B-14), `mvnw verify` vert avec données réelles**
- Branche : `fix/adapter-robustness`
- Sources : D-15 (`CONTEXT.md`), revue Dylan Dog + second avis Opus du 2026-11-21

## Objectif

Après un patch du jeu, un changement de format doit **faire échouer le chargement bruyamment**, avec une
`GameDataFormatException` et un message qui situe le problème. Le chargement ne doit jamais produire un
catalogue silencieusement incomplet ou faux. Le résultat du chargement doit aussi être **déterministe**.

## Contraintes

- **Aucune API publique ne change** : `DocsCatalogLoader.load(...)` garde ses signatures, le domaine n'est pas modifié.
- Toute erreur de format sort sous forme de `GameDataFormatException`, jamais `NumberFormatException`,
  `IllegalArgumentException` ou une autre exception brute.
- Le catalogue réel du jeu doit toujours se charger : `RealGameDataTest` passe avec `SATISFACTORY_DOCS_DIR`
  pointant sur l'installation locale.
- Les tests s'appuient sur du JSON construit en mémoire par le helper de test `Docs`, sans nouvelle fixture fichier.

## Comportements et critères d'acceptation

Légende : ✅ implémenté et testé · ⬜ à faire

### Données absentes ou renommées

| # | Situation | Résultat attendu | État |
|---|-----------|------------------|------|
| B-01 | Aucune machine `FGBuildableManufacturer` / `…VariablePower`, par exemple parce que la classe native a été renommée | `GameDataFormatException` « No machine found… » | ✅ |
| B-02 | Aucune recette retenue : `FGRecipe` absent, ou tous les `mProducedIn` hors machines | `GameDataFormatException` « No automated recipe found… » | ✅ |
| B-03 | Un groupe dont la clé `Classes` est absente, renommée ou n'est pas un tableau | `GameDataFormatException` qui nomme le groupe | ✅ |
| B-04 | Du contenu après le tableau JSON racine | `GameDataFormatException` (Jackson `FAIL_ON_TRAILING_TOKENS`) | ✅ |

Un catalogue sans items n'a pas de règle dédiée. Il échoue déjà, parce que toute recette référence alors un item inconnu.

### Doublons

| # | Situation | Résultat attendu | État |
|---|-----------|------------------|------|
| B-05 | Le même `ClassName` d'item est déclaré deux fois, dans le même groupe ou dans des groupes différents | `GameDataFormatException` « Item declared twice: X ». Avant, le premier gagnait sans bruit, et un fluide déclaré d'abord comme solide échappait au /1000. | ✅ |
| B-10 | La même machine est listée deux fois dans `mProducedIn` | Tolérée, comptée une seule fois (`distinct`). Deux machines **différentes** restent une erreur. | ✅ |

### Parsing des chaînes Unreal

| # | Situation | Résultat attendu | État |
|---|-----------|------------------|------|
| B-06 | `Amount` qui n'est pas un entier (`1.5`, `12abc`) | `GameDataFormatException`, au lieu de tronquer en 1 ou 12 | ✅ |
| B-07 | Espacement de clé modifié (`ItemClass = "…"`) | `GameDataFormatException` « Parsed 0 of 1 ». Le compteur de clés est plus tolérant que l'extracteur, donc il détecte la variante. | ✅ |
| B-08 | `Amount` hors de la plage d'un `long` | `GameDataFormatException` « Amount out of range », au lieu de `NumberFormatException` | ✅ |
| B-09 | Liste de classes non vide qui ne contient aucun nom entre guillemets | `GameDataFormatException`. `""`, une chaîne blanche ou `()` restent une liste vide. | ✅ |

### Valeurs numériques et exceptions du domaine

| # | Situation | Résultat attendu | État |
|---|-----------|------------------|------|
| B-11 | `mResourceSinkPoints` présent mais non entier | `GameDataFormatException`. Absent, il vaut toujours 0. | ✅ |
| B-12 | Le domaine rejette une donnée lue : `Amount=0`, `mProduct` vide, puissance `NaN`, sinkPoints négatif, machine ou recette en double dans `GameCatalog` | `GameDataFormatException` qui enveloppe l'`IllegalArgumentException` (la cause est conservée) et nomme la classe du jeu concernée quand elle est connue | ✅ |

### Déterminisme

| # | Situation | Résultat attendu | État |
|---|-----------|------------------|------|
| B-13 | Ordre de `catalog.machines()` et de `catalog.items()` | Stable d'une exécution à l'autre. Machines : `FGBuildableManufacturer` puis `…VariablePower`, chacune dans l'ordre du fichier. Items : ordre du fichier. Implémentation : `List.of` au lieu de `Set.of`, `LinkedHashMap` au lieu de `HashMap`. | ✅ |

### Tests manquants sur du comportement existant

Ces cas devraient passer au vert dès leur écriture. Ils verrouillent le comportement actuel contre une régression.

| # | Comportement verrouillé | État |
|---|--------------------------|------|
| B-14a | Une recette produite dans une machine `FGBuildableManufacturerVariablePower` est retenue | ✅ |
| B-14b | Une recette listant deux machines différentes → `GameDataFormatException` | ✅ |
| B-14c | Une recette qui référence un item inconnu → `GameDataFormatException` | ✅ |
| B-14d | Une forme d'item inconnue (`RF_PLASMA`) → `GameDataFormatException` | ✅ |
| B-14e | Un nom absent du fichier localisé → repli sur le nom anglais | ✅ |
| B-14f | La conversion /1000 s'applique aussi aux gaz (`RF_GAS`), pas seulement aux liquides | ✅ |

## Hors périmètre (renvoyé à l'étape 2, enrichissement du domaine, ou plus tard)

- Tout changement du domaine : `Rate` -0.0 et cohérence `equals`/`compareTo`/`isCloseTo`, `Rate.TOLERANCE`, messages des NPE sur éléments null, overflow de `fromCycle`.
- Les nouveaux attributs nécessaires au solveur : ressource brute, `sinkable`, puissance [min, max] par recette, provenance des déblocages, recette synthétique pour l'eau (D-04 révisé, D-05, D-09, D-10).
- La tolérance de `Double.parseDouble` (suffixes `d`/`f`, hexadécimal) : comportement JDK documenté, impact négligeable.
- Les noms d'affichage vides : on les garde tels quels.
- Le signalement bruyant du skip de `RealGameDataTest` en CI : il n'y a pas encore de CI.

## Vérification de fin

1. `./mvnw verify` : toute la suite passe.
2. `RealGameDataTest` lancé avec `SATISFACTORY_DOCS_DIR` sur l'installation locale passe, et il est **exécuté**, pas skippé, d'après le rapport surefire.
3. Chaque comportement ⬜ passe par son propre cycle RED → GREEN, sauf B-14, qui verrouille du comportement existant (voir plus haut).

---

# Addendum 1 — Pertes silencieuses restantes (revue du 2026-11-21)

- Statut : **validé le 2026-11-21 — implémenté (B-15 à B-20), `mvnw verify` vert avec données réelles**
- Origine : second avis Opus sur le commit `37a5e2e` (constats 1 et 2, Importants) et constats mineurs des deux passes.

## Problème

Les gardes B-01/B-02 sont **globales**. Si une seule classe native disparaît, ou si un champ change de type, le
chargement réussit avec un catalogue incomplet ou faux :

- Renommer `FGBuildableManufacturerVariablePower` fait disparaître 3 machines et leurs recettes, mais il reste 8 machines, donc rien ne se déclenche.
- Un nom inconnu dans `mProducedIn` est traité comme un établi manuel, et la recette disparaît sans erreur.
- Avec Jackson, `asText("")` renvoie `""` quand le champ est devenu un tableau ou un objet. Si `mIngredients` change de type, toutes les recettes perdent leurs ingrédients sans erreur, et le vérificateur D-16 ne le voit pas, puisqu'il relit le même catalogue.

## Relevé sur les données réelles (en-US.json, 2026-11-21)

- Classes natives lues : `FGRecipe` (872), `FGSchematic` (574), `FGItemDescriptor` (122), `FGResourceDescriptor` (13), `FGBuildableManufacturer` (8), `FGBuildableManufacturerVariablePower` (3).
- Noms qui ne sont pas des machines dans `mProducedIn` : `BP_BuildGun_C`, `FGBuildGun`, `BP_WorkBenchComponent_C`,
  `BP_WorkshopComponent_C`, `FGBuildableAutomatedWorkBench`, `Build_AutomatedWorkBench_C`. Il n'y en a pas d'autres.
- `mIngredients` est une chaîne JSON dans les 872 recettes.

## Comportements

| # | Situation | Résultat attendu |
|---|-----------|------------------|
| B-15 | Une des **classes natives requises** est absente ou n'a aucune classe. Liste : `FGRecipe`, `FGSchematic`, `FGItemDescriptor`, `FGResourceDescriptor`, `FGBuildableManufacturer`, `FGBuildableManufacturerVariablePower` | `GameDataFormatException` qui nomme la classe manquante. Cette règle remplace la garde globale B-01 sur les machines (B-02 sur les recettes automatisées reste) et couvre aussi un `FGSchematic` renommé. |
| B-16 | `mProducedIn` contient un nom qui n'est ni une machine connue ni l'un des 6 noms non automatisés relevés ci-dessus (une liste fixe, écrite dans le code) | `GameDataFormatException` qui nomme la recette et le nom inconnu. Une recette qui ne liste **que** des noms non automatisés reste ignorée, comme aujourd'hui. |
| B-17 | Un champ texte lu par l'adaptateur (`ClassName`, `mDisplayName`, `mForm`, `mIngredients`, `mProduct`, `mProducedIn`, `mManufactoringDuration`, `mPowerConsumption`, `mResourceSinkPoints`, `mType`, `mRecipes`) est présent mais n'est pas une chaîne JSON | `GameDataFormatException` qui nomme la classe et le champ. Absent : on garde la règle actuelle de chaque champ (vide ou valeur par défaut). |
| B-18 | `parseItemAmounts` reçoit une entrée non vide, autre que `()`, qui ne contient aucune clé `ItemClass` (ex. `"None"`, clé renommée) | `GameDataFormatException`, symétrique de B-09. |
| B-19 | Message d'un refus de `GameCatalog` | Le préfixe ne doit plus être doublé (« Inconsistent catalog: Inconsistent catalog: … »). |
| B-20 | Trous de tests relevés par la revue | Tests ajoutés : `Classes` non tableau (`{}`, chaîne) ; `""`, `()` et une chaîne blanche restent vides pour les deux parseurs ; `mResourceSinkPoints` absent → 0 ; doublon d'item **dans un même groupe** ; espace ou CRLF après le tableau racine accepté ; nom du groupe présent dans le message B-03. |

## Choix d'implémentation pour B-17

Accesseurs typés `requiredText(node, field)` et `optionalText(node, field, défaut)`, utilisés à chaque lecture.
L'alternative est de lier chaque classe native à un record avec Jackson (`@JsonCreator`, `required = true`).
Ce serait plus systématique, mais cela réécrit le loader. Ce choix est **renvoyé à la spec de l'étape 2**,
qui ajoute une dizaine de champs.

## Hors périmètre de l'addendum (renvoyé à la spec de l'étape 2)

- Agréger toutes les erreurs du chargement au lieu de s'arrêter à la première.
- Garder la classe native d'origine des machines (fixe ou variable, pour D-10) et des items (`FGResourceDescriptor`, pour D-09).
- Corriger la fixture `Docs.machine()`, qui donne 4 MW aux machines à puissance variable.
- Réécrire le helper `Docs` en builder sur `ObjectNode`.
- Prévoir un parseur de listes d'énumérations non quotées (`mAllowedResourceForms: "(RF_SOLID)"`), distinct de `parseClassNames`.
- Classer les classes natives supplémentaires qui portent des items à `mForm` (munitions, équipements, véhicules…) : elles ne sont pas requises par B-15.

## Vérification de fin

La même que pour l'étape 1 : `./mvnw verify` est vert, et `RealGameDataTest` est **exécuté** sur l'installation locale et passe.

---

# Addendum 2 — Champs absents et déblocages (revue du 2026-11-21, addendum 1 non commité)

- Statut : **validé le 2026-11-21 — implémenté (B-21 à B-26), `mvnw verify` vert avec données réelles**
- Origine : revue de l'addendum 1. Constat Important d'Opus (un champ absent est lu comme `""`) et constat Important de la chasse (`mUnlocks` non typé).
- **Écart reconnu** : l'addendum 1 prévoyait deux accesseurs, `requiredText` et `optionalText`. L'implémentation n'en a qu'un, `text()`, qui renvoie `""` pour un champ absent. C'était conforme à la ligne B-17 du tableau, mais pas au choix de conception validé. C'est cet écart qui laisse passer le renommage d'un champ.

## Problème

- Si un patch **renomme un champ**, par exemple `mIngredients`, `text()` lit `""` et les 291 recettes se chargent sans ingrédient. `RealGameDataTest` passe quand même. Même effet pour `mDisplayName` (noms vides), `mType` (alternatives perdues) et `mProducedIn` (recettes perdues une à une).
- Si `mUnlocks` devient une chaîne ou `null`, il n'y a rien à parcourir, et les 109 schematics d'alternative ne marquent plus aucune recette. Si `mRecipes` est renommé, ou si la valeur `EST_Alternate` change, l'effet est le même.

## Relevé sur les données réelles (en-US.json, 2026-11-21)

| Classes | Champs lus | Présence |
|---------|-----------|----------|
| Items (`mForm` ≠ `RF_INVALID`, 195) | `ClassName`, `mDisplayName` | 195/195 |
| | `mResourceSinkPoints` | **191/195**, donc optionnel |
| Machines (11) | `ClassName`, `mDisplayName`, `mPowerConsumption` | 11/11 |
| Recettes (872) | `ClassName`, `mDisplayName`, `mIngredients`, `mProduct`, `mProducedIn`, `mManufactoringDuration` | 872/872 |
| Schematics (574) | `ClassName`, `mType`, `mUnlocks` | 574/574. `mUnlocks` est toujours un tableau d'objets. |
| Entrées de `mUnlocks` (672) | `mRecipes` | **400/672**, donc optionnel : cela dépend du type de déblocage |
| Schematics `EST_Alternate` | — | 109, dont 107 ont au moins un `mRecipes` |

## Comportements

| # | Situation | Résultat attendu |
|---|-----------|------------------|
| B-21 | Un champ **requis** est absent. Les champs requis sont tous ceux du relevé, sauf `mResourceSinkPoints` et `mRecipes`, et sauf `mForm`, dont l'absence veut simplement dire « ce n'est pas un item ». Pour un item `RF_INVALID`, seuls ses champs à lui sont requis. | `GameDataFormatException` qui nomme la classe et le champ. |
| B-22 | Un champ **optionnel** est absent : `mResourceSinkPoints`, `mRecipes` dans une entrée de déblocage, `mDisplayName` dans le fichier **localisé** | Comportement actuel : 0, liste vide, repli sur le nom anglais. |
| B-23 | `mUnlocks` est présent mais n'est pas un tableau, ou l'une de ses entrées n'est pas un objet | `GameDataFormatException` qui nomme le schematic. |
| B-24 | Le fichier contient des schematics `EST_Alternate`, mais aucune recette du catalogue n'est marquée alternative | `GameDataFormatException`. Cette garde globale rattrape `mRecipes` renommé ou une structure de déblocage changée. **Elle ne voit pas une valeur `EST_Alternate` renommée** : c'est B-24b (addendum 3) qui couvre ce cas. |
| B-25 | Dans `DocsFile`, `NativeClass` n'est pas une chaîne, ou une entrée de `Classes` n'est pas un objet | `GameDataFormatException` qui nomme le groupe ou sa position. |
| B-26 | Tests | Une variante « **champ supprimé** » du test paramétré B-17 pour chaque champ requis, plus un cas pour chacun de B-22 à B-25. |

## Choix d'implémentation

Deux accesseurs sur le loader :
- `requiredText(node, field)` lève une erreur si le champ est absent ou n'est pas une chaîne ;
- `optionalText(node, field)` renvoie `""` si le champ est absent et lève une erreur s'il n'est pas une chaîne.

`text()` disparaît. Un accesseur `objects(node, field)` lit `mUnlocks` comme un tableau d'objets. `CLAUDE.md` sera corrigé : la phrase « Every text field is read through `text()` » deviendra exacte avec ces nouveaux noms.

## Hors périmètre (renvoyé à la spec de l'étape 2)

- **Monde fermé sur `mType`** (8 valeurs réelles : ResourceSink, MAM, Alternate, Custom, Milestone, Customization, Tutorial, HardDrive) et sur la **classe des entrées de déblocage** (23 classes réelles). Une fois ce monde fermé en place, `mRecipes` pourra devenir requis pour les classes qui débloquent des recettes.
- **Invariant de déblocage** : toute recette automatisée doit être débloquée par au moins un schematic. C'est vrai aujourd'hui dans les données réelles.
- Ce que veut dire « alternative » : débloquée par disque dur, ou nommée `Recipe_Alternate_*` ? 4 recettes `Recipe_Alternate_*` sont débloquées par la MAM ou un schematic Custom.
- Sortir la validation des classes requises de `map()` pour que les tests de mapping se passent de substituts, et réécrire le helper `Docs` en builder.
- Des invariants globaux sur les données réelles dans `RealGameDataTest`, par exemple au plus une recette automatisée sans ingrédient.
- Le message redondant `GameCatalog: Inconsistent catalog: […]` : il vient du domaine, qui ne change pas à cette étape.
- Une mauvaise valeur dans un fichier localisé fait échouer tout le chargement (choix « fail loud » assumé). Un fichier localisé vide retombe sur l'anglais en silence.

## Vérification de fin

`./mvnw verify` est vert. `RealGameDataTest` est **exécuté** sur l'installation locale et passe. Ensuite : revue de code, commit sur `fix/adapter-robustness`, puis **PR GitHub** conformément à `CLAUDE.md`. C'est toi qui pousses et merges.

---

# Addendum 3 — Suites de la revue de l'addendum 2 (2026-11-21)

- Statut : **validé le 2026-11-21 — implémenté (B-24b, B-27 à B-29), `mvnw verify` vert avec données réelles**
- Origine : second avis Opus sur l'addendum 2, plus les faiblesses de tests relevées par la chasse. Choix faits le 2026-11-21 : second signal pour B-24, plus les trois correctifs mineurs.
- **Écart reconnu** : B-24 affirme attraper une « nouvelle valeur de `mType` ». C'est faux tel qu'implémenté. Si `EST_Alternate` est renommé, aucun schematic n'est « déclaré », la garde ne se déclenche jamais, et on obtient 0 alternative sans aucune erreur.

## Comportements

| # | Situation | Résultat attendu |
|---|-----------|------------------|
| B-24b | Le catalogue contient des recettes automatisées nommées `Recipe_Alternate_*`, mais aucune n'est marquée alternative, par exemple parce que la valeur `EST_Alternate` a été renommée | `GameDataFormatException`. Ce signal ne dépend ni de `mType` ni de `mUnlocks` et complète B-24. La Javadoc et la ligne B-24 sont corrigées pour dire ce que chaque signal couvre. |
| B-27 | Une erreur de format est levée en lisant un fichier (`DocsFile.read`), qu'il s'agisse du fichier de structure ou du fichier localisé | Le message contient le chemin du fichier, et la cause d'origine est conservée. |
| B-28 | `mRecipes` d'une entrée de déblocage, dans **n'importe quel** schematic (pas seulement `EST_Alternate`), n'est pas une chaîne ou ne se parse pas | `GameDataFormatException`. Les recettes débloquées sont lues pour tous les schematics, et les alternatives en sont un filtre. Le littéral `EST_Alternate` n'apparaît plus qu'à un seul endroit. |
| B-29 | Tests renforcés | (a) La variante « champ supprimé » est appliquée **par sorte de classe** (items, machines, recettes, schematics) : le champ est retiré d'un seul groupe, pour que `ClassName` et `mDisplayName` soient vérifiés sur les machines et les recettes. (b) Les tests B-25 vérifient le nom ou la position du groupe dans le message. |

## Hors périmètre (renvoyé à la spec de l'étape 2)

- Le **binding Jackson vers des records**, avec propriétés requises, sous-types sur la `Class` des déblocages et chemin JSON dans les erreurs. C'est une alternative aux accesseurs écrits à la main. À trancher **avant** de concevoir le builder `Docs`, qui deviendrait inutile si le décodage passe à des records.
- Le reste des points déjà listés dans le hors-périmètre de l'addendum 2.

## Vérification de fin

`./mvnw verify` est vert. `RealGameDataTest` est exécuté et passe. Ensuite : revue de code, commit, puis PR.
