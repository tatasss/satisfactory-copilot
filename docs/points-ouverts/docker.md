# Points ouverts — Conteneurisation

- **`JAVA_TOOL_OPTIONS`** porte seul `-XX:MaxRAMPercentage=50` : le redéfinir sans le reprendre ramène le tas à 25 % de `mem_limit` (128 Mo pour 512 Mo, sous les 144 Mo mesurés suffisants), non mesuré (correction prévue, lot C).
- **Healthcheck** : `/actuator/health` agrège aussi l'espace disque ; un disque plein rend le conteneur `unhealthy` (sans redémarrage, `restart` ne regarde pas la santé) (correction prévue, lot D).
- **Pistes v2** :
  - images de 373 Mo (back, dont 315 Mo de base JRE) et 103 Mo (front, dont 10 Mo de polices, D-66) décompressées : un JRE jlink, si la taille gêne ;
  - image autonome contenant les données, poussée sur un registre privé seulement (D-49) ; publication sur GHCR ; scan de vulnérabilités (Trivy) ; endpoints `info` / `metrics` à protéger (D-53) ; HTTPS, reverse proxy et authentification sur le serveur.
