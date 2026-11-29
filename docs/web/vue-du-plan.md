# copilot-web — Chargement de la vue du plan (D-92, D-103)

Règles de `copilot-web` propres au bloc `@defer` de la vue du plan. Les règles du module sont dans [copilot-web/CLAUDE.md](../../copilot-web/CLAUDE.md).

- « Réessayer » du `@error` (D-103) passe le formulaire par `sessionStorage` (`planner-page/pending-plan.ts`, `ObjectivePanel.snapshot()` et `restore()`) ; `restore()` garde un formulaire `dirty` ou un mode déjà choisi, et un instantané illisible met `PlannerState.restoreFailed`, qui affiche un bandeau d'avertissement (D-108) ; la directive `ViewFailedMark` du bandeau met `PlannerState.viewFailed`. `web.yml` repère dagre par `acyclicer` : ses options `nodesep` et `rankdir` sont aussi écrites par `plan-layout.ts`.
