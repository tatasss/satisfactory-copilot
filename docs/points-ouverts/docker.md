# Points ouverts — Conteneurisation

- **Pistes v2** :
  - images de 373 Mo (back, dont 315 Mo de base JRE) et 103 Mo (front, dont 10 Mo de polices, D-66) décompressées : un JRE jlink, si la taille gêne ;
  - image autonome contenant les données, poussée sur un registre privé seulement (D-49) ; publication sur GHCR ; scan de vulnérabilités (Trivy) ; endpoints `info` / `metrics` à protéger (D-53) ; HTTPS, reverse proxy et authentification sur le serveur.
