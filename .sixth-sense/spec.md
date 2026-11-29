# Spec — Diagnostic : nommer les recherches du MAM qui manquent (feat/mam-missing-research)

- Statut : **validée le 2026-11-29** (choix A à D acceptés)
- Une PR : `feat/mam-missing-research`, depuis `master` @ `921a1e0` (merge de la PR #39).
- Spec précédente : `.sixth-sense/specs/mcp-robustness.md`
- Modules : `copilot-solver` (une méthode publique), `copilot-application` (le cœur), `copilot-app` et `copilot-mcp` (appel). Fonctionnalité avec logique métier : revues Dylan Dog puis Opus à la fin.

## Objectif

Fermer deux points de `docs/points-ouverts/rest-mcp.md` (recherches du MAM, D-94 à D-101) :

1. **Diagnostic sans la recherche manquante** : le message `UNREACHABLE` nomme l'item verrouillé et cite les recherches du MAM en général, sans dire laquelle le débloquerait.
2. **Pas de prérequis** (sa conséquence visible) : le carburant de fusée demande « Carburant de fusée », « Turbocarburant » et « Charbon compacté » ; avec la seule première, le diagnostic parle d'une boucle au lieu de nommer les deux autres.

Les prérequis eux-mêmes restent hors périmètre (D-94 : le joueur coche chaque recherche).

## Comportement

### 1. Trouver les recherches qui manquent

1. Nouvelle méthode publique du solveur, `ProductionPlanner.unreachable(catalog, request)` : le seul diagnostic préalable (`Reachability`), sans LP, avec les mêmes recettes, sources libres et cibles que `plan`. Rend `Optional<Infeasible>`.
2. `PlanningUseCase.missingResearch(query)`, appelée seulement quand le plan est `UNREACHABLE` :
   1. Ajouter à la demande toutes les recherches proposées (`MamTree.offered`) que la demande ne coche pas, au même palier et avec les mêmes alternatives. Si la cible reste inatteignable, rendre une liste vide : la cause est ailleurs (palier, alternative, item sans recette).
   2. Sinon, réduire cet ensemble : retirer chaque recherche ajoutée, de la dernière à la première dans l'ordre d'affichage (arbre, puis nom), et la garder retirée si la cible reste atteignable. Le résultat est un ensemble minimal (aucune recherche n'y est superflue), et les premières dans l'ordre d'affichage restent en cas d'alternative.
   3. Rendre ces recherches dans l'ordre d'affichage.
3. Chaque essai est un diagnostic d'atteignabilité seul (point fixe sur les recettes), sans LP : 45 recherches proposées sur les vraies données, environ 90 essais au plus.

### 2. Le dire

1. `PlanningUseCase.explain(query, infeasible)` rend le texte français : celui d'`InfeasibleExplanation.of` aujourd'hui, suivi, si des recherches manquent, de « Coche la recherche du MAM « A » pour débloquer l'objectif. » ou « Coche les recherches du MAM « A », « B » et « C » pour débloquer l'objectif. ».
2. Le REST (`PlanMapper.toInfeasible`, `detail` du 422) et le MCP (`plan_production`) utilisent ce texte. Le MCP ajoute une ligne « mamResearchIds à ajouter : Research_…, Research_… », pour que le client puisse relancer sans lire `list_mam_research`.
3. Le contrat REST ne change pas (aucun nouveau champ, `openapi.json` inchangé) : le client web affiche déjà le `detail`.

### Ajustements des revues

- La cause générale est remplacée par « Objectif inatteignable : il manque une recherche (des recherches) du MAM pour produire <cibles>. » quand des recherches suffisent : elle parlait d'une boucle pour le carburant de fusée (revue Opus).
- Les recherches retirées du jeu (« Discontinued - … ») sont retirées les premières (revue Dylan Dog).

## Fichiers

- `copilot-solver/.../ProductionPlanner.java` (+ test) : `unreachable`.
- `copilot-application/.../planning/PlanningUseCase.java` (+ `PlanningUseCaseTest`) : `missingResearch`, `explain`. `InfeasibleExplanation` reçoit les recherches manquantes.
- `copilot-app/.../PlanningService.java`, `PlanMapper.java` (+ test du 422) ; `copilot-mcp/.../CopilotTools.java` (+ `CopilotToolsTest`).
- Docs : `docs/decisions/D-112.md` (+ index de `CONTEXT.md`, section MAM de `docs/decisions/README.md`), points déplacés de `docs/points-ouverts/rest-mcp.md` vers `docs/historique.md`, `copilot-application/CLAUDE.md` (cas d'usage), `copilot-solver/CLAUDE.md` (nouvelle méthode publique).

## Tests (TDD)

1. Solveur : `unreachable` rend le même `Infeasible` que `plan` pour une cible verrouillée, et vide pour une cible atteignable.
2. Cas d'usage, fixture : carburant au palier 9 sans recherche → « Coche la recherche du MAM « … » » (la première des deux qui le débloquent dans l'ordre d'affichage) ; avec la recherche cochée, aucune suggestion (le plan existe) ; cible verrouillée par le palier seulement (plastique au palier 4) → message inchangé, sans suggestion.
3. Cas d'usage : la réduction ne garde que les recherches nécessaires (une recherche superflue ajoutée par l'étape 1 n'est pas citée).
4. REST : le `detail` du 422 contient la phrase. MCP : le texte contient la phrase et la ligne des ids.
5. Vraies données (`RealGameMamResearchTest`, conditionné à `SATISFACTORY_DOCS_DIR`) : carburant de fusée avec la seule « Carburant de fusée » cochée → « Turbocarburant » et « Charbon compacté » cités.

## Choix à valider

- **A.** Recherche par ajout de toutes puis retrait une à une (ensemble minimal, déterministe). Écartés : n'essayer que des recherches seules (ne trouve pas le carburant de fusée, qui en demande deux de plus) ; chercher le plus petit ensemble possible (combinatoire).
- **B.** Seulement les recherches du MAM : le palier et les alternatives ne sont pas suggérés (le point ouvert ne porte que sur le MAM ; une suggestion de palier serait une autre fonctionnalité).
- **C.** Texte seulement pour le REST (pas de champ `missingMamResearch` dans le 422) ; ids en plus dans le MCP. Écarté pour l'instant : un champ structuré que le client web cocherait d'un clic (changement de contrat, à garder en piste).
- **D.** La suggestion promet l'atteignabilité, pas un plan au débit demandé : les plafonds peuvent encore limiter (plan partiel au calcul suivant).
