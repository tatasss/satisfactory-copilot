# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository. It holds only the rules that apply everywhere. Each module has its own `CLAUDE.md` with its specific rules: read it before working in that module.

## Project

Satisfactory Copilot: a production planner for the game Satisfactory. It reads the game's own data files, builds a domain model of items, machines and recipes, computes production plans with a linear-programming solver, exposes them through a REST API and will display them in an Angular client.

Code comments, Javadoc, messages and UI texts are written in **French**, so keep new ones in French. Tests have names that describe the behavior.

The domain language, the decision index (D-xx) and the open points are in [CONTEXT.md](CONTEXT.md); the details are in `docs/`, to read only when needed.

## Modules

Hexagonal split, enforced by the module boundaries:

| Module | Role | Rules |
|--------|------|-------|
| `copilot-domain` | pure domain model, no dependencies except test ones | [CLAUDE.md](copilot-domain/CLAUDE.md) |
| `copilot-gamedata` | adapter that reads the game's `Docs/*.json` into a `GameCatalog` | [CLAUDE.md](copilot-gamedata/CLAUDE.md) |
| `copilot-solver` | LP solver (ojAlgo) that computes production plans | [CLAUDE.md](copilot-solver/CLAUDE.md) |
| `copilot-app` | inbound REST adapter (Spring Boot), the only module allowed to depend on Spring | [CLAUDE.md](copilot-app/CLAUDE.md) |
| `copilot-web` | Angular client of the REST API | [CLAUDE.md](copilot-web/CLAUDE.md) |

## Java backend

The four Java modules form a Java 25 multi-module Maven build (ojAlgo 58 is compiled for Java 22+). Use the Maven wrapper (Maven 3.9.16): `mvn` is not on PATH on this machine. Use `./mvnw` from bash and `.\mvnw.cmd` from PowerShell.

```bash
./mvnw -q verify                    # build + all tests
./mvnw -q -pl copilot-domain test   # one module (add -am for the modules it depends on)
./mvnw -q -pl copilot-domain test -Dtest=RecipeTest   # one class (Class#method for one method)
```

- Tests use JUnit 5 + AssertJ (JUnit 6 in `copilot-app`, where the Spring Boot BOM wins), with `snake_case` method names.
- Jackson 3 only (`tools.jackson`): Jackson 2 is banned in every module by the `maven-enforcer` rule `un-seul-jackson` (D-25).
- Tests on the real game data (`RealGameDataTest`, `RealGameSolverTest`) are skipped unless `SATISFACTORY_DOCS_DIR` points at the game's `CommunityResources/Docs` folder.

## Docker

A single image (D-49 to D-56): `copilot-app` serves the API and the built Angular front (SPA fallback to `index.html`), on port 8080. The game data is never in the image: the folder holding `en-US.json` and `fr.json` is mounted read-only on `/data/docs`.

```bash
cp .env.example .env               # then set SATISFACTORY_DOCS_DIR (required)
docker compose up --build          # http://localhost:8080 (bound to 127.0.0.1; COPILOT_BIND, COPILOT_PORT)
```

- The `Dockerfile` builds the front (Node 24), then `copilot-app` without running the tests (they run in `maven.yml` and `web.yml`), then a non-root (UID 10001) `eclipse-temurin` 25 JRE Alpine image with the layered jar and a healthcheck on `/actuator/health`.
- `.github/workflows/docker.yml` builds the image on every PR and smoke-tests it on the test fixture.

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
