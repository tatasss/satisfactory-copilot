# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository. It holds only the rules that apply everywhere. Each module has its own `CLAUDE.md` with its specific rules: read it before working in that module.

## Project

Satisfactory Copilot: a production planner for the game Satisfactory. It reads the game's own data files, builds a domain model of items, machines and recipes, computes production plans with a linear-programming solver, exposes them through a REST API and an MCP server for AI clients, and displays them in an Angular client.

Code comments, Javadoc, messages and UI texts are written in **French**, so keep new ones in French. Tests have names that describe the behavior.

The domain language, the decision index (D-xx) and the open points are in [CONTEXT.md](CONTEXT.md); the details are in `docs/`, to read only when needed.

## Modules

Hexagonal split, enforced by the module boundaries:

| Module | Role | Rules |
|--------|------|-------|
| `copilot-domain` | pure domain model, no dependencies except test ones | [CLAUDE.md](copilot-domain/CLAUDE.md) |
| `copilot-gamedata` | adapter that reads the game's `Docs/*.json` into a `GameCatalog` | [CLAUDE.md](copilot-gamedata/CLAUDE.md) |
| `copilot-solver` | LP solver (ojAlgo) that computes production plans | [CLAUDE.md](copilot-solver/CLAUDE.md) |
| `copilot-application` | use cases shared by the inbound adapters (catalog loading, plan query validation, planning, search), plain Java | [CLAUDE.md](copilot-application/CLAUDE.md) |
| `copilot-app` | inbound REST adapter (Spring Boot), the only module allowed to depend on Spring | [CLAUDE.md](copilot-app/CLAUDE.md) |
| `copilot-mcp` | inbound MCP adapter (stdio, official MCP Java SDK), no Spring | [CLAUDE.md](copilot-mcp/CLAUDE.md) |
| `copilot-web` | Angular client of the REST API | [CLAUDE.md](copilot-web/CLAUDE.md) |

## Java backend

The six Java modules form a Java 25 multi-module Maven build (ojAlgo 58 is compiled for Java 22+). Use the Maven wrapper (Maven 3.9.16): `mvn` is not on PATH on this machine. Use `./mvnw` from bash and `.\mvnw.cmd` from PowerShell.

```bash
./mvnw -q verify                    # build + all tests
./mvnw -q -pl copilot-domain test   # one module (add -am for the modules it depends on)
./mvnw -q -pl copilot-domain test -Dtest=RecipeTest   # one class (Class#method for one method)
```

- Tests use JUnit 5 + AssertJ (JUnit 6 in `copilot-app`, where the Spring Boot BOM wins), with `snake_case` method names.
- Jackson 3 only (`tools.jackson`): Jackson 2 is banned in every module by the `maven-enforcer` rule `un-seul-jackson` (D-25).
- Tests on the real game data (`RealGameDataTest`, `RealGameSolverTest`) are skipped unless `SATISFACTORY_DOCS_DIR` points at the game's `CommunityResources/Docs` folder.

## Docker

Two containers, started and stopped separately in Docker Desktop (D-57), built from one `Dockerfile` with two targets:
- `back` (`--target back`): `copilot-app` only, non-root (UID 10001) `eclipse-temurin` 25 JRE Alpine with the layered jar, healthcheck on `/actuator/health`. The game data is never in the image: the folder holding `en-US.json` and `fr.json` is mounted read-only on `/data/docs`.
- `front` (`--target front`): the built Angular client in `nginxinc/nginx-unprivileged` (UID 101) with `docker/nginx/nginx.conf` (SPA fallback, `no-cache` for `index.html` and a year of `immutable` cache for Angular's hashed files (D-67), gzip), kept outside `copilot-web/` so an nginx change does not rebuild Angular. nginx relays `/api/`, `/v3/api-docs` and `/swagger-ui` to `back` through Docker's DNS (a recreated back is found again) with the `X-Forwarded-*` headers the back needs for its same-origin CORS check; `/actuator` answers 404.

The compose starts `front` once `back` is healthy. Ports, bound to 127.0.0.1 by default: front on `COPILOT_BIND`:`COPILOT_FRONT_PORT` (8090), back on `COPILOT_BACK_BIND`:`COPILOT_BACK_PORT` (8091), away from the dev ports 8080 and 4200. After pulling a compose change that renames or removes a service, run `docker compose up -d --build --remove-orphans` (the former single `copilot` service would otherwise keep running and hold port 8080).

```bash
cp .env.example .env               # then set SATISFACTORY_DOCS_DIR (required)
docker compose up -d --build       # client http://localhost:8090, API and Swagger http://localhost:8091
```

- The tests are not run in the `Dockerfile` (they run in `maven.yml` and `web.yml`).
- `.github/workflows/docker.yml` builds both images and smoke-tests the whole compose stack on the test fixture on every PR.

## Workflow
- Ne jamais commencer une implémentation sans une spec validée explicitement par moi.
- Après un roundtable, s'arrêter et attendre mon feu vert.

## Git
- Ne jamais commiter ni pousser sur main.
- Une branche par fonctionnalité, intégrée via une PR GitHub.
- La description de PR résume la spec, les choix faits et le résultat de la code review.
- Ne jamais merger une PR : c'est moi qui merge.

## Coût
- Petite tâche (< 3 fichiers, pas de logique métier) : pas de sous-agents, pas de roundtable, implémentation directe en TDD.
- Lancer Dylan Dog une seule fois à la fin de la fonctionnalité, pas après chaque tâche.
- Ne jamais lire en entier les fichiers Docs.json du jeu (10 Mo) : utiliser les fixtures de test.
- Lancer Maven en mode silencieux (mvn -q verify) et ne montrer que les erreurs.
