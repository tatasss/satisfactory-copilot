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
