# copilot-web

Client Angular de Satisfactory Copilot. Il consomme l'API REST de [copilot-app](../copilot-app/CLAUDE.md). Les règles générales (workflow, Git, coût, langue) sont dans le [CLAUDE.md racine](../CLAUDE.md).

Ce fichier est un socle : il sera complété quand la spec du front sera validée.

## Outillage

- Dernière version stable d'Angular au moment du `ng new`, avec la CLI Angular et npm.
- Préférer les outils du MCP `angular-cli` aux commandes shell équivalentes. Avant d'écrire du code, charger les bonnes pratiques de la version installée (`get_best_practices`) et vérifier une API douteuse avec `search_documentation`.
- Commandes : `ng serve` (sur `:4200`), `ng test`, `ng build`. Comme pour Maven, lancer les tests et le build en mode silencieux et ne montrer que les erreurs.
- `copilot-web` n'est pas branché dans le build Maven pour l'instant (point ouvert).

## Angular

- Composants standalone uniquement, jamais de `NgModule`.
- `changeDetection: ChangeDetectionStrategy.OnPush` sur chaque composant, application zoneless.
- État en signals : `signal`, `computed`, `linkedSignal`, `input()`, `output()`, `model()`. Pas de `@Input` / `@Output` décorés, pas de `BehaviorSubject` pour l'état local.
- Templates en control flow natif (`@if`, `@for` avec `track`, `@switch`, `@defer`), jamais `*ngIf` / `*ngFor`.
- Injection avec `inject()`, pas par le constructeur.
- Formulaires typés.
- Pas de logique métier dans les templates : la déplacer dans des `computed` ou des services.
- Accessibilité : contrôles natifs, libellés explicites, navigation au clavier.

## Accès à l'API

- Tous les appels HTTP passent par des services dédiés (`httpResource` pour les lectures, `HttpClient` pour `POST /api/plans`). Les composants ne construisent jamais d'URL.
- URL de base configurable. En dev, le back-end tourne sur `http://localhost:8080`, et le CORS de `copilot-app` autorise déjà `http://localhost:4200`.
- Les types TypeScript reflètent les DTO du contrat OpenAPI de `copilot-app` (Swagger UI sur `/swagger-ui.html`), jamais le domaine Java. Un changement de DTO côté `copilot-app` se répercute ici.
- Les erreurs sont des `ProblemDetail` : `type` `/problems/<code>`, `errors [{field, message}]` en 400, plan infaisable en 422, 500 sans détail. Le `detail` est déjà en français, on l'affiche tel quel. Les erreurs de champ s'affichent sur le champ concerné.

## Code et tests

- TypeScript en mode `strict`, pas de `any`.
- Commentaires et textes de l'interface en français.
- Tests avec le runner par défaut de la CLI (Vitest). Leurs noms décrivent le comportement attendu. Les tests de services simulent HTTP avec `provideHttpClientTesting`, jamais un vrai back-end.
