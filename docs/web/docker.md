# copilot-web — Image Docker (D-57)

Règles de `copilot-web` propres à l'image du front, à lire avant de toucher à nginx. Les règles du module sont dans [copilot-web/CLAUDE.md](../../copilot-web/CLAUDE.md).

Le conteneur `front` sert le build de production avec nginx, configuré hors de ce dossier dans `docker/nginx/` : `nginx.conf` (fallback SPA, `no-cache` pour `index.html`, cache `immutable` d'un an pour les fichiers hachés `nom-XXXXXXXX.ext` du build (D-67), gzip, relais de `/api/`, `/v3/api-docs` et `/swagger-ui` vers le conteneur `back`, `/actuator` en 404 ; `client_max_body_size 17m` sur `/api/`, pour que le back réponde son 413 JSON au-delà de 16 Mo, D-121) et `nginx-proxy.conf` (en-têtes `X-Forwarded-*` dont le back a besoin pour accepter un POST de même origine). **Une route ne doit pas finir par un segment contenant un point** : nginx la prendrait pour un fichier et répondrait 404. Voir la section Docker du [CLAUDE.md racine](../../CLAUDE.md).
