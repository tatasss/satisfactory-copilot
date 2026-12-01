# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository. It holds only the rules that apply everywhere. Each module has its own `CLAUDE.md` with its specific rules: read it before working in that module.

## Project

Satisfactory Copilot: a production planner for the game Satisfactory. It reads the game's own data files, builds a domain model of items, machines and recipes, computes production plans with a linear-programming solver, exposes them through a REST API and an MCP server for AI clients, and displays them in an Angular client.

Code comments, Javadoc, messages and UI texts are written in **French**, so keep new ones in French. Tests have names that describe the behavior.

The domain language and the decision index (D-xx) are in [CONTEXT.md](CONTEXT.md), the open points in [docs/points-ouverts.md](docs/points-ouverts.md); the details are in `docs/`, to read only when needed. What to do when the game's expansion comes out, and the import of the progression from a save file, are in [docs/extension.md](docs/extension.md). How to work is in « Démarche » below.

## Modules

Hexagonal split, enforced by the module boundaries:

| Module | Role | Rules |
|--------|------|-------|
| `copilot-domain` | pure domain model, no dependencies except test ones | [CLAUDE.md](copilot-domain/CLAUDE.md) |
| `copilot-gamedata` | adapter that reads the game's `Docs/*.json` into a `GameCatalog` | [CLAUDE.md](copilot-gamedata/CLAUDE.md) |
| `copilot-solver` | LP solver (ojAlgo) that computes production plans | [CLAUDE.md](copilot-solver/CLAUDE.md) |
| `copilot-application` | use cases shared by the inbound adapters (catalog loading, plan query validation, planning, search, factory report) and the tool catalog shared by the MCP server and the assistant, plain Java | [CLAUDE.md](copilot-application/CLAUDE.md) |
| `copilot-claude` | outbound adapter to the Claude API (JDK `HttpClient`, SSE stream, Jackson 3, no SDK), behind the `LanguageModel` port of the assistant, no Spring | [CLAUDE.md](copilot-claude/CLAUDE.md) |
| `copilot-app` | inbound REST adapter (Spring Boot), the only module allowed to depend on Spring | [CLAUDE.md](copilot-app/CLAUDE.md) |
| `copilot-mcp` | inbound MCP adapter (stdio, official MCP Java SDK), no Spring | [CLAUDE.md](copilot-mcp/CLAUDE.md) |
| `copilot-web` | Angular client of the REST API | [CLAUDE.md](copilot-web/CLAUDE.md) |

## Java backend

The seven Java modules form a Java 25 multi-module Maven build (ojAlgo 58 is compiled for Java 22+). Use the Maven wrapper (Maven 3.9.16): `mvn` is not on PATH on this machine. Use `./mvnw` from bash and `.\mvnw.cmd` from PowerShell.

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
- `back` (`--target back`): `copilot-app` only, non-root (UID 10001) `eclipse-temurin` 25 JRE Alpine with the layered jar, healthcheck on `/actuator/health`. The game data is never in the image: the folder holding `en-US.json` and `fr.json` is mounted read-only on `/data/docs`. The assistant key (`ANTHROPIC_API_KEY`, with `ANTHROPIC_MODEL` and `ANTHROPIC_EFFORT`) comes from `.env` only, never from the image; without it the assistant reports itself unavailable (D-131). Enable the versioned git hook once with `git config core.hooksPath .githooks`.
- `front` (`--target front`): the built Angular client in `nginxinc/nginx-unprivileged` (UID 101) with `docker/nginx/nginx.conf` (SPA fallback, `no-cache` for `index.html` and a year of `immutable` cache for Angular's hashed files (D-67), gzip), kept outside `copilot-web/` so an nginx change does not rebuild Angular. nginx relays `/api/`, `/v3/api-docs` and `/swagger-ui` to `back` through Docker's DNS (a recreated back is found again) with the `X-Forwarded-*` headers the back needs for its same-origin CORS check; `/actuator` answers 404.

The compose starts `front` once `back` is healthy. Ports, bound to 127.0.0.1 by default: front on `COPILOT_BIND`:`COPILOT_FRONT_PORT` (8090), back on `COPILOT_BACK_BIND`:`COPILOT_BACK_PORT` (8091), away from the dev ports 8080 and 4200. After pulling a compose change that renames or removes a service, run `docker compose up -d --build --remove-orphans` (the former single `copilot` service would otherwise keep running and hold port 8080).

```bash
cp .env.example .env               # then set SATISFACTORY_DOCS_DIR (required)
docker compose up -d --build       # client http://localhost:8090, API and Swagger http://localhost:8091
```

- The tests are not run in the `Dockerfile` (they run in `maven.yml` and `web.yml`).
- `.github/workflows/docker.yml` builds both images and smoke-tests the whole compose stack on the test fixture on every PR.

## Démarche

Valable pour toute tâche. Une **petite tâche** touche moins de 3 fichiers sans logique métier ; tout le reste est une **fonctionnalité**.

1. **Branche** : partir de `master` sur une branche `feat/…` ou `docs/…`. Jamais de commit ni de push sur `master`.
2. **Spec** : l'écrire dans `.sixth-sense/spec.md`, après avoir archivé la précédente dans `.sixth-sense/specs/`. Pour une petite tâche, elle est courte : objectif, fichiers, tests.
3. **Roundtable** : seulement pour une fonctionnalité qui a des choix de conception. Après le roundtable, s'arrêter et attendre mon feu vert.
4. **Validation** : ne pas écrire de code avant que j'aie validé la spec explicitement.
5. **Implémentation en TDD** : petite tâche sans sous-agents ; fonctionnalité avec les sous-agents Sixth Sense si utile (4 au plus en parallèle).
6. **Vérification** : `./mvnw -q verify`, plus `npm run lint`, `npm test` et `npm run build` si `copilot-web` est touché. Ne montrer que les erreurs.
7. **Revues** : pour une fonctionnalité, une revue Dylan Dog puis une revue Opus, une fois chacune, à la fin et pas après chaque tâche. Pour une petite tâche, aucune revue.
8. **Documentation**, dans la même branche :
   - nouvelle décision : son fichier [`docs/decisions/D-xx.md`](docs/decisions/README.md) (sujet, section, texte, statut) et une ligne courte dans l'index de [CONTEXT.md](CONTEXT.md) ; réviser une décision : soit une rubrique « Révision » dans son fichier et sa ligne d'index mise à jour (comme D-04), soit une nouvelle décision D-yy avec « Révisée par D-yy » dans le fichier et la ligne d'index de l'ancienne (comme D-52 et D-57) ; une nouvelle section de roundtable ajoute son préambule et la liste de ses décisions dans [`docs/decisions/README.md`](docs/decisions/README.md) ;
   - question laissée ouverte ou limite notée sans correction : dans le fichier de son thème sous [`docs/points-ouverts/`](docs/points-ouverts.md) ; un point tranché passe dans [`docs/historique.md`](docs/historique.md) ;
   - règle technique d'un module : dans le `CLAUDE.md` du module si elle vaut pour tout travail dans ce module, sinon dans `docs/<module>/<sujet>.md` (`<module>` : le nom du module sans `copilot-`, comme `web`, `solver`, `gamedata`, `app`, `mcp`), avec un renvoi d'une ligne depuis le `CLAUDE.md` qui dit quand le lire, par noms de classes ou de fichiers.
9. **Commit et PR** : je pousse (le hook Sixth Sense bloque `git push`), puis Claude ouvre la PR avec `gh pr create`. Sa description résume la spec, les choix faits et le résultat des revues. Ne jamais merger : c'est moi qui merge.

Coût : ne jamais lire en entier les fichiers `Docs/*.json` du jeu (10 Mo), utiliser les fixtures de test.
