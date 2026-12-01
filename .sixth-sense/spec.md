# Spec — Catalogue d'outils partagé (feat/assistant-tools)

- Statut : **validée le 2026-12-01**
- Depuis `master` @ `dee6da7`. PR 1 sur 3 de l'assistant de « Mon usine » (D-137).
- **Fonctionnalité** (plus de 3 fichiers, refactor entre modules) : `copilot-application`, `copilot-mcp`, la doc. Revues Dylan Dog puis Opus à la fin.
- Décisions : D-126 à D-137 (roundtable du 2026-12-01), dont D-129 pour cette PR. La doc du roundtable (décisions, index, points ouverts) part avec cette PR.

## Objectif

Rendre les outils du copilote indépendants du SDK MCP, pour que l'assistant (PR 2) les donne à l'API Claude sans les dupliquer. **Aucun changement visible du serveur MCP** : mêmes noms, descriptions, schémas, résultats et messages d'erreur.

## Aujourd'hui

- `copilot-mcp/…/CopilotTools.java` (357 lignes) : lit les arguments, appelle les cas d'usage, construit la sortie. Il n'utilise que Jackson 3, SLF4J et nos classes, rien du SDK.
- `Arguments.java` et `ToolOutcome.java` : lecture des arguments et résultat d'un outil, sans le SDK.
- `ToolDefinitions.java` : noms, titres, descriptions (en anglais, D-62), schémas d'entrée et de sortie (chaînes JSON), puis branchement sur le SDK (`Tool`, `SyncToolSpecification`, annotations lecture seule, `toResult`).

## Changements

### `copilot-application` : nouveau paquet `com.satisfactorycopilot.application.tools`

- **`CopilotTools`**, **`Arguments`** et **`ToolOutcome`** y sont déplacés tels quels. Seule la visibilité change, là où le MCP doit encore les voir : `ToolOutcome` et ses accesseurs sont publics, ses fabriques `success` et `failure` restent internes au paquet ; `Arguments` reste interne au paquet.
- **`ToolDefinition`** (nouveau record) : `name`, `title`, `description`, `inputSchema` et `outputSchema` (chaînes JSON, comme aujourd'hui), et `handler` (`Function<Map<String, Object>, ToolOutcome>`). Tous les outils sont en lecture seule et idempotents ; c'est dit dans la Javadoc, pas dans un champ.
- **`ToolCatalog`** (nouveau) : `static List<ToolDefinition> all(CopilotTools tools)`, les quatre outils dans l'ordre actuel (`search_items`, `list_alternate_recipes`, `list_mam_research`, `plan_production`). Les descriptions et les constantes de schéma (`RATES`, `TARGETS`, `LIMITS`, `NAMED`, `*_INPUT`, `*_OUTPUT`) y passent **mot pour mot**.
- **SLF4J** : `CopilotTools` journalise une erreur interne (`guarded`). `copilot-application` reçoit `org.slf4j:slf4j-api`, sans liaison : le MCP garde `slf4j-simple`, l'app REST a celle de Spring Boot. La version (2.0.17) devient une propriété `slf4j.version` du pom racine, **hors** du `dependencyManagement` (écart à la spec, vu à l'implémentation) : une entrée héritée y passerait devant le BOM Spring Boot importé par `copilot-app`, qui garde ainsi sa version.
- Ce n'est **pas** un cas d'usage de plus au sens de REST : `copilot-app` ne l'utilise pas encore (ce sera la PR 2).

### `copilot-mcp`

- `ToolDefinitions` ne garde que la traduction : `all(List<ToolDefinition> definitions, McpJsonMapper json)` construit chaque `Tool` (nom, titre, description, schémas, annotations lecture seule) et son `SyncToolSpecification` (`callHandler` vers `definition.handler()`, puis `toResult`).
- `McpMain` appelle `ToolDefinitions.all(ToolCatalog.all(tools), json)` ; `McpMain.tools(env)` construit toujours `CopilotTools`.
- `CopilotTools.java`, `Arguments.java`, `ToolOutcome.java` disparaissent du module.

### Hors de cette PR

- Le schéma de `plan_production` sans `tier`, `mamResearchIds` ni `schematicIds` pour l'assistant (D-130), et l'outil `factory_machines` (D-128) : PR 2. Le catalogue est conçu pour qu'un adaptateur ajoute ses outils ou dérive une variante d'un schéma, mais aucune variante n'est écrite ici.

## Tests (TDD)

- **`CopilotToolsTest` déplacé** dans `copilot-application` (même paquet que la classe), sans changement de ses cas : il tourne déjà sur `FixtureCatalog`, qui est dans les tests de ce module.
- **`ToolCatalogTest`** (nouveau, dans `copilot-application`) :
  - les quatre outils, dans l'ordre, avec leurs noms ;
  - chaque schéma d'entrée et de sortie est un objet JSON valide de `"type": "object"` (lu par Jackson 3) ;
  - `plan_production` déclare `targets` obligatoire et refuse les propriétés en plus (`additionalProperties: false`) ;
  - le `handler` de chaque définition appelle le bon outil (un appel sur la fixture renvoie le même résultat que la méthode de `CopilotTools`).
- **`McpStdioEndToEndTest`** et **`McpMainTest`** restent dans `copilot-mcp` et passent sans changement : ils prouvent que le MCP n'a pas bougé vu du client (`tools/list`, chaque outil, erreurs, stdout propre).
- **Garde contre la dérive** : un test de `copilot-mcp` compare, outil par outil, la description et les schémas exposés par `ToolDefinitions` à ceux de `ToolCatalog` (aucune réécriture en route).

## Documentation

- `copilot-application/CLAUDE.md` : section `tools` (catalogue neutre, D-129 ; consommé par `copilot-mcp`, bientôt par l'assistant ; descriptions en anglais ; validation par `Arguments`, `PlanQueryValidator` et `CatalogQueries`).
- `copilot-mcp/CLAUDE.md` : la puce « Tools » renvoie à `copilot-application` pour les outils, et ne garde que la traduction vers le SDK.
- `CLAUDE.md` racine : la ligne `copilot-application` du tableau mentionne le catalogue d'outils.
- `CONTEXT.md` : glossaire « Serveur MCP » complété par « Catalogue d'outils ».
- README : rien dans cette PR (il change avec les PR 2 et 3).

## Vérification

`./mvnw -q verify` (les tests du MCP de bout en bout compris). Rien à vérifier dans `copilot-web`. Sous Windows : désactiver le serveur MCP de la session avant le build (jar verrouillé).

## Livraison

Commit de la doc du roundtable, puis commit du déplacement. Tu pousses, puis j'ouvre la PR avec `gh pr create`.

## Rappel hors code

D-131 conseille une **clé dédiée** à l'appli. Une clé déjà utilisée pour une autre application marche, mais une fuite obligerait à la révoquer pour les deux, et la dépense des deux serait mélangée dans la console.

## Revues (2026-12-01)

- **Dylan Dog** : aucun critique. Corrigé : la garde CI `System.out` ne couvrait plus le code déplacé (étendue à tous les modules que le jar du MCP embarque). Notés sans correction : le texte du catalogue n'est pas figé par un test (seule la non-dérive MCP ↔ catalogue l'est) ; l'E2E ne lance pas le jar shadé (vérifié à la main : classes, `slf4j-simple`, stdout vide).
- **Opus** : aucun critique, aucune régression. Corrigé : Jackson 3 déclaré dans `copilot-application` ; doc des modules (un adaptateur change le format d'une définition, jamais son contenu ; exception `tools` à « l'adaptateur construit sa sortie » ; dépendances) ; glossaire « Outil MCP » ; précisions de D-129 et D-130. Optionnel, non fait : une règle enforcer qui interdirait le SDK MCP dans `copilot-application`.

## À reprendre dans la spec de la PR 2 (revue Opus)

- La variante `plan_production` de l'assistant est produite dans `copilot-application` (par exemple `ToolCatalog.forSave(tools, progress)`), avec une entrée typée (`CopilotTools.planProduction(args, progress)`), sa propre liste d'arguments acceptés (sinon `tier` ou `mamResearchIds` envoyés quand même donnent une erreur sur `schematicIds`), ses descriptions sans `tier` ni `mamResearchIds` (aussi dans `list_mam_research` et `list_alternate_recipes`), et la ligne « mamResearchIds à ajouter » de D-112 adaptée.
- `alternateRecipeIds` retiré du schéma de l'assistant, alternatives possédées imposées (précision de D-130), à confirmer.
- `factory_machines`, la boucle d'outils et le condensé dans un paquet de l'assistant de `copilot-application` ; `copilot-claude` ne fait que sérialiser.
