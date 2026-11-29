# Spec — Petits points du MCP : langue et message des plafonds (feat/mcp-small-points)

- Statut : **validée le 2026-11-29** (choix A à C acceptés)
- Une PR : `feat/mcp-small-points`, depuis `master` @ `394de25` (merge de la PR #40).
- Spec précédente : `.sixth-sense/specs/mam-missing-research.md`
- Module : `copilot-application` (partagé par le REST et le MCP). Fonctionnalité (logique sur plusieurs fichiers) : revues Dylan Dog puis Opus à la fin.

## Objectif

Fermer deux limites de `docs/points-ouverts/rest-mcp.md` (« Serveur MCP », revue Dylan Dog du 2026-11-28) :

1. **Langue sensible à la casse** : `COPILOT_GAME_DATA_LOCALE=en-us` cherche `en-us.json`, absent sur un système de fichiers sensible à la casse (Linux, image Docker). Vaut aussi pour `copilot.game-data.locale` du REST, qui passe par la même classe.
2. **Message de l'eau** : toute ressource brute qui n'est pas une source libre reçoit « l'eau n'a pas de plafond », ce qui n'est juste qu'avec les données actuelles (D-09).

## Comportement

### 1. Le fichier de langue est trouvé sans tenir compte de la casse

1. `DocsDirectoryCatalogSource` cherche le fichier de langue parmi les fichiers du dossier : d'abord le nom exact `<langue>.json`, sinon l'unique fichier dont le nom est le même sans tenir compte de la casse (`fr` trouve `fr.json` ; `en-us` trouve `en-US.json` ; `FR` trouve `fr.json`). La règle est la même sous Windows et sous Linux, puisqu'elle compare les noms lus dans le dossier.
2. Plusieurs fichiers de ce nom à la casse près, sans nom exact (possible sous Linux seulement) : échec « Plusieurs fichiers correspondent à la langue <langue> : … », avec la correction de la langue.
3. Aucun : le message actuel (« Le fichier …/<langue>.json est introuvable (…) »).
4. `locale()` reste `Locale.forLanguageTag(langue)`, déjà insensible à la casse.

### 2. Le message nomme l'item refusé

1. Une ressource brute qui n'est pas une source libre reçoit « <nom de l'item> n'a pas de plafond : son extraction est une recette, pas une source libre (D-09) », avec le nom localisé (« Eau n'a pas de plafond : … »).
2. Les autres refus ne changent pas (« item inconnu », « n'est pas une ressource brute plafonnable »).

### Ajustements des revues

- Seuls les fichiers réguliers comptent, et toute erreur de lecture du dossier finit en message français (revue Dylan Dog).
- Le refus du plafond donne aussi l'id, comme les refus voisins : « Eau (Desc_Water_C) n'a pas de plafond : … » (revue Opus). D-24 est marquée « Révisée par D-113 ».

## Fichiers

- `copilot-application/.../catalog/DocsDirectoryCatalogSource.java` (+ test).
- `copilot-application/.../planning/PlanQueryValidator.java` (+ test) ; `copilot-mcp/.../McpStdioEndToEndTest.java` et tests REST qui citent l'ancien texte.
- Docs : `docs/decisions/D-113.md` (+ index de `CONTEXT.md`), points déplacés de `docs/points-ouverts/rest-mcp.md` vers `docs/historique.md`, `copilot-application/CLAUDE.md` (règle du fichier de langue).

## Tests (TDD)

1. `DocsDirectoryCatalogSourceTest` : langue `FR` et `Fr` → catalogue chargé depuis `fr.json`, `locale()` = français ; langue `de` → message actuel.
2. Un dossier où l'on crée `x.json` et `X.json` n'est possible que sous Linux : le cas ambigu est testé seulement si le système de fichiers distingue la casse (test conditionné, ou fonction pure de choix testée sur une liste de noms).
3. `PlanQueryValidatorTest` : plafond sur l'eau → « Eau n'a pas de plafond : son extraction est une recette, pas une source libre (D-09) ».

## Choix à valider

- **A.** Choix du fichier par comparaison des noms lus dans le dossier (même règle partout). Écarté : mettre la langue en forme canonique (`en-us` → `en-US`), qui ne marche que pour les étiquettes connues et laisse `FR.json` introuvable.
- **B.** Ambiguïté sous Linux : échec explicite plutôt que choisir l'un des fichiers.
- **C.** Message générique avec le nom localisé de l'item, plutôt qu'une liste des cas connus.
