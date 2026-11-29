# Spec — Robustesse du serveur MCP (feat/mcp-robustness)

- Statut : **validée le 2026-11-29** (choix A à D acceptés)
- Une PR : `feat/mcp-robustness`, depuis `master` @ `c51e64a` (merge de la PR #37 ; la PR #38 est encore ouverte, seuls des fichiers de docs sont communs).
- Spec précédente : `.sixth-sense/specs/web-form-open-points.md` (celle de la PR #38 est archivée dans `.sixth-sense/specs/web-polish-open-points.md`).
- Modules : `copilot-mcp` et `copilot-application` (recherche). Fonctionnalité (logique sur plusieurs fichiers) : revues Dylan Dog puis Opus à la fin.

## Objectif

Fermer trois limites de `docs/points-ouverts/rest-mcp.md` (« Serveur MCP », revue Dylan Dog du 2026-11-28) :

1. **Exception inattendue au démarrage** : `McpMain` ne traduit que `CatalogUnavailableException`. Une `UncheckedIOException` du chargeur ou de `MapMaxima.load()` sort en trace anglaise sur stderr (code 1, stdout vide).
2. **Erreurs graves de la JVM** : `CopilotTools.guarded` n'attrape que les `RuntimeException`. Une `StackOverflowError` ou une `OutOfMemoryError` sortirait du gestionnaire de l'outil.
3. **Recherche** : les lettres sans décomposition Unicode (ß, ł, ø, œ) ne sont pas repliées ; la longueur minimale compte des unités UTF-16 (un emoji passe pour 2 caractères) ; une recherche faite seulement de séparateurs (« -- ») répond une liste vide.

## Comportement

### 1. Toute erreur de démarrage a son message français

1. `McpMain.run` attrape, après `CatalogUnavailableException`, toute autre `RuntimeException` levée en construisant les outils. Sur stderr : « Satisfactory Copilot (MCP) ne peut pas démarrer : erreur inattendue en chargeant les données du jeu (<message>). », puis « Correction : vérifier que le dossier de SATISFACTORY_DOCS_DIR est lisible et que ses fichiers sont ceux du jeu ; la trace suit pour un rapport de bogue. », puis la trace. Code 1, stdout vide, protocole jamais ouvert.
2. Pour le tester, `run` reçoit la fabrique des outils (`Function<Map<String, String>, CopilotTools>`) ; `main` passe `McpMain::tools`.

### 2. Les erreurs graves d'un outil répondent « Erreur interne du serveur. »

1. `guarded` attrape aussi `StackOverflowError` et `OutOfMemoryError` : trace sur stderr, réponse « Erreur interne du serveur. » (`isError`), le serveur reste en vie. Les autres `Error` (liaison, assertion) sortent comme aujourd'hui : elles signalent un jar cassé.
2. `guarded` devient visible du paquet pour être testé directement.

### 3. Recherche

1. `normalize` replie, après la décomposition NFD, les lettres sans décomposition : ß → ss, ẞ → ss, æ → ae, œ → oe, ø → o, ł → l, đ → d, ð → d, þ → th, ı → i (et leurs majuscules, par la mise en minuscules faite avant). « grosse » trouve « Große », « oeuf » trouve « Œuf ».
2. La longueur minimale compte les **lettres et chiffres** (points de code `Character.isLetterOrDigit`) de la recherche normalisée, et non plus les unités UTF-16. « -- », « 😀 » ou « a- » sont refusés : « query : doit contenir au moins 2 lettres ou chiffres, reçu « -- » ». Le schéma d'entrée de l'outil dit « at least 2 letters or digits ».

## Fichiers

- `copilot-mcp/.../McpMain.java` (+ `McpStdioEndToEndTest` ou un nouveau `McpMainTest`) : point 1.
- `copilot-mcp/.../CopilotTools.java` (+ `CopilotToolsTest`) : point 2 ; message mis à jour.
- `copilot-mcp/.../ToolDefinitions.java` : description de `query`.
- `copilot-application/.../CatalogQueries.java` (+ `CatalogQueriesTest`) : point 3.
- Docs : `docs/decisions/D-111.md` (+ ligne d'index de `CONTEXT.md`), points déplacés de `docs/points-ouverts/rest-mcp.md` vers `docs/historique.md`, `copilot-mcp/CLAUDE.md` (erreurs de démarrage et des outils).

## Tests (TDD)

1. `McpMainTest` : une fabrique qui lève `UncheckedIOException("disque illisible")` → code 1, stderr contient le message français et la correction, stdout vide.
2. `CopilotToolsTest` : `guarded` avec une `StackOverflowError`, puis une `OutOfMemoryError` → `isError`, « Erreur interne du serveur. ».
3. `CatalogQueriesTest` : `normalize` replie « Große Œuf Ølstrøm Łódź » en « grosse oeuf olstrom lodz » ; « -- », « 😀 » et « a- » refusés avec le nouveau message ; « é1 » accepté.

## Choix à valider

- **A.** Point 1 : un message générique « erreur inattendue » plus la trace, plutôt qu'un message par type d'exception (les causes réelles sont inconnues ; `UncheckedIOException` n'a jamais été observée).
- **B.** Point 2 : attraper `StackOverflowError` et `OutOfMemoryError` seulement, pas `Throwable`. Après un débordement de pile ou un manque de mémoire, la pile est déroulée et le serveur peut répondre ; les autres `Error` restent fatales.
- **C.** Point 3 : table explicite de lettres repliées (latin courant), pas de bibliothèque de translittération (ICU, dépendance lourde pour 195 items).
- **D.** Point 3 : le minimum compte les lettres et chiffres ; ce refus remplace la liste vide de « -- ».
