# syntax=docker/dockerfile:1
# Images de Satisfactory Copilot (D-49 à D-57), une par cible :
#   docker build --target back  : copilot-app (API), JRE 25 Alpine, UID 10001 ;
#   docker build --target front : client Angular servi par nginx, qui relaie /api et Swagger vers « back ».
# Les données du jeu ne sont jamais dans une image : le dossier qui contient en-US.json et fr.json est monté
# en lecture seule sur /data/docs du back (D-49).

# --- Étape 1 : front Angular (D-52) ---------------------------------------------------------------------------
FROM node:24.22-alpine3.24 AS web
WORKDIR /src/copilot-web
COPY copilot-web/package.json copilot-web/package-lock.json ./
RUN --mount=type=cache,target=/root/.npm npm ci --no-audit --no-fund
# Le client HTTP est généré depuis le contrat OpenAPI de copilot-app (D-28, D-29).
COPY copilot-app/openapi.json /src/copilot-app/openapi.json
COPY copilot-web/ ./
# prebuild lance gen:api, puis ng build produit dist/copilot-web/browser/. Ni lint ni tests ici (web.yml, D-56).
RUN npm run build

# --- Étape 2 : back-end Java (D-50) ---------------------------------------------------------------------------
FROM eclipse-temurin:25.0.5.1_2-jdk-alpine-3.24 AS app
WORKDIR /src
COPY mvnw pom.xml ./
COPY .mvn/ .mvn/
COPY copilot-domain/ copilot-domain/
COPY copilot-gamedata/ copilot-gamedata/
COPY copilot-solver/ copilot-solver/
COPY copilot-application/ copilot-application/
# Le réacteur Maven lit le POM de chaque module ; le serveur MCP n'est pas dans l'image (D-65), son POM suffit.
COPY copilot-mcp/pom.xml copilot-mcp/pom.xml
# Idem pour le client Claude, tant que copilot-app ne le tire pas (D-127) : le réacteur lit son POM.
COPY copilot-claude/pom.xml copilot-claude/pom.xml
COPY copilot-app/ copilot-app/
# Tests compilés (copilot-app dépend du test-jar de copilot-gamedata) mais pas lancés (maven.yml, D-56).
RUN --mount=type=cache,target=/root/.m2 \
    sh mvnw -q -B -pl copilot-app -am package -DskipTests
# Jar en couches : une nouvelle version ne pousse que la petite couche de l'application (D-50).
RUN cp copilot-app/target/copilot-app-*.jar application.jar \
    && java -Djarmode=tools -jar application.jar extract --layers --destination /extracted

# --- Cible front : nginx non privilégié (UID 101, port 8080) avec le client buildé (D-57) ---------------------
FROM nginxinc/nginx-unprivileged:1.31.7-alpine3.24 AS front
# Deux workers : « auto » en lancerait un par cœur de l'hôte (et non du conteneur), au risque de dépasser mem_limit.
USER root
RUN sed -i 's/^worker_processes .*/worker_processes 2;/' /etc/nginx/nginx.conf \
    && grep -q '^worker_processes 2;' /etc/nginx/nginx.conf
USER 101
# Config nginx hors de copilot-web/ : la modifier ne relance pas le build Angular de l'étape « web ».
COPY docker/nginx/nginx.conf /etc/nginx/conf.d/default.conf
COPY docker/nginx/nginx-proxy.conf /etc/nginx/copilot-proxy.conf
COPY --from=web /src/copilot-web/dist/copilot-web/browser/ /usr/share/nginx/html/
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=3s --start-period=10s --retries=3 \
    CMD wget -qO /dev/null http://127.0.0.1:8080/ || exit 1

# --- Cible back : copilot-app seul (D-50) ----------------------------------------------------------------------
FROM eclipse-temurin:25.0.5.1_2-jre-alpine-3.24 AS back
RUN addgroup -S -g 10001 app && adduser -S -u 10001 -G app -H -s /sbin/nologin app
WORKDIR /app
# Des couches les plus stables aux plus changeantes ; les modules copilot-* vont dans « application ».
COPY --from=app /extracted/dependencies/ ./
COPY --from=app /extracted/spring-boot-loader/ ./
COPY --from=app /extracted/snapshot-dependencies/ ./
COPY --from=app /extracted/application/ ./

# Configuration par défaut de l'image, surchargeable par variable d'environnement ; aucun secret (D-55).
# Le front relaie l'API en même origine : aucune origine CORS, et les X-Forwarded-* de nginx sont lus (D-54).
ENV SATISFACTORY_DOCS_DIR=/data/docs \
    COPILOT_CORS_ALLOWED_ORIGINS= \
    SERVER_FORWARD_HEADERS_STRATEGY=native

USER 10001
EXPOSE 8080
# Santé seule (D-53) ; le catalogue étant chargé au démarrage, UP implique un catalogue chargé (D-24, D-51).
HEALTHCHECK --interval=30s --timeout=3s --start-period=30s --retries=3 \
    CMD wget -qO- http://localhost:8080/actuator/health || exit 1
# Tas à 50 % de la mémoire du conteneur (D-51), sur la ligne de commande pour qu'un JAVA_TOOL_OPTIONS redéfini ne le
# perde pas ; elle l'emporte sur JAVA_TOOL_OPTIONS : pour changer le tas, changer mem_limit.
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=50", "-jar", "/app/application.jar"]
