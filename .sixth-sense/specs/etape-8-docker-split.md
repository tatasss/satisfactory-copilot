# Spec — Étape 8 : deux conteneurs back / front pilotables depuis Docker Desktop (D-57)

- Statut : **validée le 2026-11-28** (points à confirmer : tous acceptés, ports tranchés)
- Une PR : `feat/docker-split`, depuis `master` @ merge de la PR #14.
- Spec précédente : `.sixth-sense/specs/etape-7-docker.md`
- Révise D-52 (une seule image), et ajuste D-55 (compose) et D-56 (CI).

## Objectif

Dans Docker Desktop, le projet `satisfactory-copilot` montre **deux conteneurs**, `back` (l'API) et `front` (le client). Chacun se démarre et s'arrête séparément. Démarrer le projet lance d'abord le back, puis le front **une fois le back sain**. L'appli est servie par le front sur `http://localhost:8090`, sans CORS, car le front relaie `/api` vers le back. Le back est aussi publié, sur `http://localhost:8091`, pour appeler l'API et Swagger en direct. Les deux ports sont réglables dans `.env`, et leurs valeurs par défaut évitent les ports du dev (8080 et 4200).

## Hors périmètre

- Mode dev dans Docker (code monté, rechargement à chaud) : le dev reste `ng serve` + `spring-boot:run`.
- Publication des images, HTTPS, authentification (inchangé, pistes v2).
- Le lanceur Windows `scripts/dev.ps1` de la branche `feat/dev-launcher` : abandonné, branche supprimée en local (jamais poussée).

## Décision D-57

**Deux images construites par un seul `Dockerfile` multi-cibles, deux services dans le compose.**

| | `back` | `front` |
|---|---|---|
| Cible du Dockerfile | `back` : JRE 25 Alpine, jar en couches, UID 10001 (comme aujourd'hui, **sans** le front) | `front` : `nginxinc/nginx-unprivileged:1.31-alpine3.24` (UID 101, port 8080) + le build Angular |
| Image | `satisfactory-copilot-back:local` | `satisfactory-copilot-front:local` |
| Port publié | `${COPILOT_BIND:-127.0.0.1}:${COPILOT_BACK_PORT:-8091}:8080` (API et Swagger en direct) | `${COPILOT_BIND:-127.0.0.1}:${COPILOT_FRONT_PORT:-8090}:8080` |
| Santé | `/actuator/health` (inchangé) | `wget` sur `/` |
| Démarrage | — | `depends_on: back: condition: service_healthy` |
| Mémoire | `mem_limit: 512m` (D-51) | `mem_limit: 64m` (à mesurer) |
| Données du jeu | volume en lecture seule (D-49, inchangé) | aucune |

**Rôle de nginx (`docker/nginx/nginx.conf`, nouveau ; déplacé hors de `copilot-web/` à la revue Opus) :**
- **Fichiers du client** : `try_files $uri $uri/ /index.html` (fallback SPA), `Cache-Control: no-cache`. Un fichier statique absent (`/assets/absent.js`) répond 404.
- **Relais vers le back** : `/api/`, `/v3/api-docs`, `/swagger-ui/` et `/swagger-ui.html` partent vers `http://back:8080`, avec `X-Forwarded-Proto`, `X-Forwarded-Host` et `X-Forwarded-Port`. `/actuator` n'est **pas** relayé : il reste interne.
- **Back redémarré** : le relais passe par le résolveur DNS de Docker (`resolver 127.0.0.11`, `proxy_pass` sur une variable). Ainsi, nginx retrouve le back même si celui-ci est recréé avec une autre IP.
- **Back arrêté** : le relais renvoie 502 et le client affiche son bandeau « Le serveur ne répond pas » (D-36). Le front, lui, reste sain.
- **Compression** gzip pour JS, CSS et JSON : elle répond à la piste « compression » des points ouverts.

**Conséquences dans `copilot-app` :**
- `SpaFallbackConfig` et `SpaFallbackTest` sont **supprimés**, avec les ressources `spa-test/`. nginx fait désormais le fallback et l'en-tête de cache, et le back ne sert plus de fichiers statiques. Le mécanisme de D-52 n'a donc plus d'usage.
- Le reste est inchangé : `ProxiedCorsTest` (le back reçoit les `X-Forwarded-*` de nginx, liste CORS vide), `ActuatorTest`, et les messages « pas lisible ».

**Image `back` :** elle perd la couche du front et la variable `SPRING_WEB_RESOURCES_STATIC_LOCATIONS`. Les autres `ENV` (D-55) sont inchangés.

## CI (`docker.yml`)

- Le build passe par **le compose lui-même** (`docker compose build`, cache `type=gha` par `bake` ou `build-push-action` par cible). Le test de fumée lance `docker compose up -d --wait` avec `SATISFACTORY_DOCS_DIR` pointé sur la fixture. On vérifie donc aussi `depends_on` et les healthchecks.
- Vérifications sur le front (`COPILOT_FRONT_PORT`), et sur le back pour sa santé et son port publié :
  - `/` et `/xyz` contiennent `<app-root`, avec `Cache-Control: no-cache` ;
  - `/api/items` répond 200 en JSON, et `/api/inconnu` 404 en problem+json ;
  - le preflight CORS d'une autre origine répond 403 ;
  - `/actuator/health` répond 404, car il n'est pas relayé ;
  - les UID valent 10001 pour le back et 101 pour le front ;
  - `/actuator/health` répond UP en direct sur le port du back, et les deux ports suivent les variables (la CI utilise d'autres valeurs que les défauts).
- Tailles des deux images dans le résumé du job.

## Tâches

1. **TDD sur `copilot-app`** : suppression de `SpaFallbackConfig` et de ses tests ; `./mvnw -q verify` vert.
2. **`Dockerfile`** : cibles `back` et `front` ; `docker/nginx/nginx.conf` ; `.dockerignore` inchangé.
3. **`compose.yaml`** : services `back` et `front`. `COPILOT_PORT` devient `COPILOT_FRONT_PORT` (défaut 8090), et `COPILOT_BACK_PORT` (défaut 8091) est ajouté. Mise à jour de `.env.example`, du `.env` local et de la section Docker de `CLAUDE.md`.
4. **CI** : `docker.yml` comme ci-dessus.
5. **Vérification à la main dans Docker Desktop** : démarrer le projet (le back puis le front), arrêter et redémarrer le back seul (le client affiche le bandeau, puis revient), arrêter le front seul.
6. **Décisions et doc** : D-57 dans `docs/decisions.md` et `CONTEXT.md` ; D-52 marquée « Révisée par D-57 » ; mise à jour des points ouverts ; Dylan Dog sur le diff ; PR.

## Points confirmés à la validation (2026-11-28)

1. **Ports (tranché le 2026-11-28)** : front et back réglables, `COPILOT_FRONT_PORT` (8090) et `COPILOT_BACK_PORT` (8091), liés à `COPILOT_BIND` (127.0.0.1). Swagger est joignable des deux côtés. Les ports internes restent 8080 dans les deux conteneurs.
2. **Suppression de `SpaFallbackConfig`.** Variante : le garder pour pouvoir revenir à une seule image. Je ne la recommande pas : ce serait du code mort en production.
3. **Un seul `Dockerfile` multi-cibles**, plutôt que deux fichiers : l'étape de build Angular et le contexte restent partagés.
4. **Sur `restart: unless-stopped`** : un conteneur que tu arrêtes dans Docker Desktop reste arrêté. Au redémarrage de Docker Desktop, il ne revient que s'il tournait au moment de l'arrêt.
