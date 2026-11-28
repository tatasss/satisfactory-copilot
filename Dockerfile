# syntax=docker/dockerfile:1
# Image unique de Satisfactory Copilot (D-49 à D-56) : copilot-app sert l'API et le front Angular buildé.
# Les données du jeu ne sont jamais dans l'image : le dossier qui contient en-US.json et fr.json est monté
# en lecture seule sur /data/docs (D-49).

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
COPY copilot-app/ copilot-app/
# Tests compilés (copilot-app dépend du test-jar de copilot-gamedata) mais pas lancés (maven.yml, D-56).
RUN --mount=type=cache,target=/root/.m2 \
    sh mvnw -q -B -pl copilot-app -am package -DskipTests
# Jar en couches : une nouvelle version ne pousse que la petite couche de l'application (D-50).
RUN cp copilot-app/target/copilot-app-*.jar application.jar \
    && java -Djarmode=tools -jar application.jar extract --layers --destination /extracted

# --- Étape 3 : image finale ------------------------------------------------------------------------------------
FROM eclipse-temurin:25.0.5.1_2-jre-alpine-3.24
RUN addgroup -S -g 10001 app && adduser -S -u 10001 -G app -H -s /sbin/nologin app
WORKDIR /app
# Des couches les plus stables aux plus changeantes ; les modules copilot-* vont dans « application ».
COPY --from=app /extracted/dependencies/ ./
COPY --from=app /extracted/spring-boot-loader/ ./
COPY --from=app /extracted/snapshot-dependencies/ ./
COPY --from=web /src/copilot-web/dist/copilot-web/browser/ ./static/
COPY --from=app /extracted/application/ ./

# Configuration par défaut de l'image, surchargeable par variable d'environnement ; aucun secret (D-55).
ENV SATISFACTORY_DOCS_DIR=/data/docs \
    COPILOT_CORS_ALLOWED_ORIGINS= \
    SERVER_FORWARD_HEADERS_STRATEGY=native \
    SPRING_WEB_RESOURCES_STATIC_LOCATIONS=file:/app/static/ \
    JAVA_TOOL_OPTIONS=-XX:MaxRAMPercentage=50

USER 10001
EXPOSE 8080
# Santé seule (D-53) ; le catalogue étant chargé au démarrage, UP implique un catalogue chargé (D-24, D-51).
HEALTHCHECK --interval=30s --timeout=3s --start-period=30s --retries=3 \
    CMD wget -qO- http://localhost:8080/actuator/health || exit 1
ENTRYPOINT ["java", "-jar", "/app/application.jar"]
