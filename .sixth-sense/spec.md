# Spec — Étape 7 : conteneurisation (D-49 à D-56)

- Statut : **validée le 2026-11-28** (points à confirmer : tous acceptés)
- Une PR : `feat/docker`, depuis `master` @ `origin/master` du 2026-11-28 (PR #13 mergée).
- Spec précédente : `.sixth-sense/specs/etape-6-plan-graph.md`
- Sources : `CONTEXT.md` et `docs/decisions.md`, section « Conteneurisation » : D-49 à D-56, issues du roundtable du 2026-11-28.

## Objectif

Une seule image Docker où `copilot-app` sert l'API **et** le front Angular buildé, sans CORS en production, lancée en local par `docker compose up --build`, et prête à être déployée telle quelle sur un serveur. Les données du jeu ne sont jamais dans l'image : elles sont montées en lecture seule (D-49). La CI construit l'image et la fait tourner sur la fixture à chaque PR (D-56).

## Hors périmètre

- Publication sur un registre (GHCR ou autre), scan de vulnérabilités (Trivy).
- Déploiement serveur : HTTPS, reverse proxy, authentification, choix de l'hébergeur.
- Image autonome contenant les données du jeu (piste v2 de D-49, registre privé seulement).
- Endpoints Actuator autres que `health` (`info`, `metrics`, `prometheus`).
- Optimisation du démarrage : cache AOT, JRE jlink, image native (D-50, D-51).
- Tout changement du contrat de l'API ou du front Angular : le front utilise déjà une URL de base relative (`api.config.ts`, `baseUrl: ''`).

## Faits relevés (2026-11-28)

- `en-US.json` et `fr.json` pèsent 10,6 Mo chacun ; ils ne sont pas dans le dépôt.
- Le jar actuel pèse 28,9 Mo et démarre en **1,5 à 1,7 s** avec les vraies données (JDK 25, Windows, deux mesures).
- La fixture `copilot-gamedata/src/test/resources/docs-sample.{en-US,fr}.json` existe.
- `npm run build` lance `prebuild` → `gen:api`, qui lit `../copilot-app/openapi.json` : l'étape Node a besoin de ce fichier.
- `mvnw` est en LF (`.gitattributes`), et sa fonction `trim` absorbe le CRLF de `maven-wrapper.properties`. On le lance par `sh mvnw`, sans compter sur le bit exécutable.
- `ApiExceptionHandler` étend `ResponseEntityExceptionHandler` : une URL `/api/...` inconnue répond aujourd'hui 404 en ProblemDetail, et doit le rester.

## Tranche C1 — `copilot-app` (TDD ; D-52, D-53, D-54)

### Actuator (D-53)

- Dépendance `spring-boot-starter-actuator` (version gérée par le BOM de Spring Boot 4.2.0).
- `application.yml` :
  ```yaml
  management:
    endpoints.web.exposure.include: health
    endpoint.health:
      show-details: never
      probes.enabled: true
  ```
- Tests (`@SpringBootTest` sur la fixture, comme les tests existants) :
  - `GET /actuator/health` → 200, corps `{"status":"UP"}` sans `components` ni `details` ;
  - `GET /actuator/health/liveness` et `/readiness` → 200 ;
  - `GET /actuator/env`, `/actuator/info` et `/actuator/beans` → 404.
- Le contrat `openapi.json` (D-28) ne doit pas changer : springdoc n'expose pas Actuator par défaut. `OpenApiContractTest` le vérifie déjà.

### Fallback SPA (D-52)

- Un contrôleur `SpaFallbackController` dans un nouveau paquet `com.satisfactorycopilot.app.web` répond aux GET dont le chemin :
  - n'a **pas d'extension** dans son dernier segment (pas de `.`) ;
  - ne commence **pas** par `/api`, `/actuator`, `/v3/api-docs`, `/swagger-ui` ni `/swagger-ui.html`.

  Il fait un `forward:/index.html`, servi par les ressources statiques.
- Le mécanisme exact (motifs `PathPattern` avec exclusion par expression régulière, ou un `PathResourceResolver` personnalisé) est choisi pendant le TDD. Le comportement ci-dessous est la référence.
- Les ressources statiques viennent de `spring.web.resources.static-locations`. Le défaut de Spring Boot reste en dev ; l'image fixe `file:/app/static/`.
- Tests, avec `static-locations=classpath:/spa-test/` contenant un `index.html` et un `app.js` de test :

| Requête | Attendu |
|---|---|
| `GET /` | 200, contenu d'`index.html` |
| `GET /xyz`, `GET /a/b/c` | 200, contenu d'`index.html` |
| `GET /app.js` | 200, contenu d'`app.js` |
| `GET /absent.js` | 404 |
| `GET /api/inconnu` | 404 ProblemDetail (inchangé) |
| `GET /api/items` | 200 JSON (inchangé) |
| `GET /actuator/health` | 200 JSON (pas `index.html`) |
| `GET /v3/api-docs`, `GET /swagger-ui/index.html` | servis par springdoc (pas `index.html`) |
| `POST /xyz` | pas `index.html` (405 ou 404) |

- Sans `index.html` (en dev, sans front buildé), `GET /xyz` répond 404, ce qui ne change rien au dev.

### CORS derrière un proxy (D-54)

- Aucun changement de `CorsConfig`. On vérifie que `COPILOT_CORS_ALLOWED_ORIGINS=` (chaîne vide) donne bien une **liste vide** et ne démarre pas en erreur. Sinon, on ajuste la liaison (par exemple en filtrant les valeurs vides) et on écrit le test qui le montre.
- `server.forward-headers-strategy` n'est **pas** mis dans `application.yml` : seule l'image le fixe (D-55), parce que le dev n'a pas de proxy et qu'accepter les `X-Forwarded-*` sans proxy permet à un client de mentir sur son schéma et son hôte.
- Tests avec la liste vide et `server.forward-headers-strategy=native` :
  - `POST /api/plans` avec `Origin: https://copilot.example.com`, `Host: app:8080`, `X-Forwarded-Proto: https` et `X-Forwarded-Host: copilot.example.com` → pas 403 (le plan est calculé) ;
  - le même POST **sans** les `X-Forwarded-*` → 403, ce qui montre que le premier test vérifie bien quelque chose ;
  - `POST /api/plans` avec `Origin: https://ailleurs.example` et les `X-Forwarded-*` de `copilot.example.com` → 403.
- Si `native` ne s'applique pas dans `MockMvc`, qui ne passe pas par Tomcat, ces tests passent par `@SpringBootTest(webEnvironment = RANDOM_PORT)` avec un vrai client HTTP.

## Tranche C2 — `Dockerfile` et `.dockerignore` (D-50, D-51, D-52, D-55)

Les deux fichiers sont à la racine. Le Dockerfile est en trois étapes, avec des images en version mineure épinglée, relevée au moment de l'écrire. BuildKit est utilisé pour les montages de cache.

1. **`web`** (`node:24-alpine`) :
   - copie de `copilot-web/package.json` et `package-lock.json`, puis `npm ci` avec un cache npm monté (`--mount=type=cache`) ;
   - copie de `copilot-app/openapi.json` puis de `copilot-web/` ;
   - `npm run build`, qui génère le client puis construit → `copilot-web/dist/copilot-web/browser/`.
2. **`app`** (`eclipse-temurin:25-jdk-alpine`) :
   - copie de `mvnw`, `.mvn/`, du `pom.xml` racine et des quatre modules Java (pas `copilot-web`) ;
   - `sh mvnw -q -B -pl copilot-app -am package -DskipTests`, avec `~/.m2` monté en cache ;
   - `java -Djarmode=tools -jar copilot-app/target/copilot-app-*.jar extract --layers --launcher --destination /extracted`.
3. **finale** (`eclipse-temurin:25-jre-alpine`) :
   - `addgroup -S -g 10001 app && adduser -S -u 10001 -G app app` ;
   - `WORKDIR /app` ;
   - un `COPY --from=app` par couche, de la plus stable à la plus changeante : `dependencies`, `spring-boot-loader`, `snapshot-dependencies`, `application` ;
   - `COPY --from=web .../browser/ /app/static/` ;
   - `ENV` :
     - `SATISFACTORY_DOCS_DIR=/data/docs`,
     - `COPILOT_CORS_ALLOWED_ORIGINS=`,
     - `SERVER_FORWARD_HEADERS_STRATEGY=native`,
     - `SPRING_WEB_RESOURCES_STATIC_LOCATIONS=file:/app/static/`,
     - `JAVA_TOOL_OPTIONS=-XX:MaxRAMPercentage=75` ;
   - `USER 10001`, `EXPOSE 8080` ;
   - `HEALTHCHECK --interval=30s --timeout=3s --start-period=30s --retries=3 CMD wget -qO- http://localhost:8080/actuator/health || exit 1` ;
   - `ENTRYPOINT ["java", "-jar", "/app/copilot-app.jar"]` (nom du lanceur produit par `extract --launcher`, à vérifier).
- `.dockerignore` : `.git`, `**/node_modules`, `**/target`, `**/dist`, `**/.angular`, `.env*`, `**/application-dev.yml`, `.claude`, `.sixth-sense`, `.idea`, `*.iml`, `docs`.
- **Mesures**, consignées dans la PR et dans D-50 / D-51 :
  - la taille de l'image, avec la taille de chaque couche (`docker history`) ;
  - le temps de démarrage dans le conteneur, avec les vraies données montées ;
  - la mémoire occupée, avec les vraies données (`docker stats` après un plan calculé), pour fixer `mem_limit` à cette valeur avec une marge d'environ 50 %, arrondie.
- Vérification à la main, sur ta machine : `docker build .`, puis un lancement sur les vraies données (front, plan calculé, graphe affiché).

## Tranche C3 — `compose.yaml`, `.env.example`, documentation (D-55)

- `compose.yaml` à la racine, comme dans D-55, avec `mem_limit` issue de la mesure de C2.
- `.env.example` commité, avec les commentaires en français :
  - `SATISFACTORY_DOCS_DIR` (obligatoire, chemin de l'hôte) ;
  - `COPILOT_GAME_DATA_LOCALE` (`fr` par défaut) ;
  - `SPRINGDOC_SWAGGER_UI_ENABLED` / `SPRINGDOC_API_DOCS_ENABLED` (commentés, pour couper Swagger).
- `.gitignore` : ajouter `.env`. Ta ligne `application-dev.yml`, déjà présente dans le dossier de travail, est commitée avec.
- `CLAUDE.md` racine, section « Java backend » ou nouvelle section « Docker » : `docker compose up --build`, la variable obligatoire, l'URL `http://localhost:8080`. Il n'y a pas de README dans le dépôt ; on n'en crée pas.
- Vérification : sans `SATISFACTORY_DOCS_DIR`, `docker compose up` échoue avec le message de `:?`. Avec la variable, l'application répond sur `http://localhost:8080`.

## Tranche C4 — CI `.github/workflows/docker.yml` (D-56)

- Déclencheurs : `pull_request` et `push` sur `master`, sans `paths`. Permissions `contents: read`.
- Étapes :
  1. `actions/checkout@v4` ;
  2. `docker/setup-buildx-action` ;
  3. `docker/build-push-action` : `push: false`, `load: true`, `tags: satisfactory-copilot:ci`, `cache-from/to: type=gha,mode=max` ;
  4. le test de fumée en bash :
     - copier la fixture dans `$RUNNER_TEMP/docs/` sous les noms `en-US.json` et `fr.json` ;
     - lancer `docker run -d` avec ce dossier monté en `/data/docs:ro`, sur le port 8080 ;
     - attendre l'état `healthy` (`docker inspect --format '{{.State.Health.Status}}'`) pendant 90 s au plus ; en cas d'échec, afficher `docker logs` ;
     - vérifier que `curl -fsS /` et `/xyz` contiennent `<app-root` ;
     - vérifier que `/api/items` répond 200 avec du JSON ;
     - vérifier que `docker exec … id -u` donne `10001` ;
  5. la taille de l'image (`docker image inspect --format '{{.Size}}'`, en Mo) dans `$GITHUB_STEP_SUMMARY`.
- `maven.yml` et `web.yml` ne changent pas. Le check obligatoire reste un réglage de protection de branche, que tu fais toi-même.

## Tranche C5 — Fin de la fonctionnalité

- Points ouverts de `CONTEXT.md` : les limites acceptées et les pistes v2.
  - Pistes v2 : image autonome privée, publication sur GHCR, Trivy, `info` / `metrics`, jlink, HTTPS et authentification sur le serveur.
  - Limites acceptées : par exemple l'architecture amd64 seule en CI, et la confiance faite aux `X-Forwarded-*` dès que l'image est exposée sans proxy.
- D-50 et D-51 complétés avec les mesures.
- Dylan Dog une seule fois, sur tout le diff. Corrections, puis la PR : la spec, les choix faits, les mesures et le résultat de la revue. Tu merges.

## Ordre et commits

1. Décisions D-49 à D-56 et cette spec (déjà écrites, un commit).
2. C1, en TDD, un commit par sous-partie si c'est utile.
3. C2.
4. C3.
5. C4. Le test de fumée tourne pour de vrai sur la PR.
6. C5.

## Points confirmés à la validation (2026-11-28)

1. **`server.forward-headers-strategy` fixé seulement dans l'image**, pas dans `application.yml`. Sans proxy devant le conteneur, un client peut envoyer de faux `X-Forwarded-*`. Les conséquences sont faibles ici : pas d'authentification, et la seule chose touchée est la décision CORS. On l'accepte et on le note en point ouvert.
2. **`docs/` exclu du contexte Docker** : la maquette PDF et les décisions n'ont rien à faire dans l'image.
3. **Pas de README créé**, la documentation de lancement va dans `CLAUDE.md`. Variante : créer un `README.md` court, plus naturel pour un dépôt qui publiera une image.
4. **amd64 seulement** en CI. Un serveur ARM (Raspberry Pi, Ampere) demanderait `platforms: linux/amd64,linux/arm64` avec QEMU, ce qui rallonge le build. Ça reste une piste.
