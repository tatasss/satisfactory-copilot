# Spec — Conteneur : tas de la JVM et santé sans le disque (feat/container-jvm-health)

- Statut : **validée le 2026-11-29** (lots C et D de `.sixth-sense/specs/conclude-open-points.md`)
- Depuis `feat/catalog-docs-dir` @ `fe71572` (pas encore sur `master`), pour éviter un conflit sur `docs/points-ouverts/`.
- **Petite tâche** : `Dockerfile`, `application.yml`, `ActuatorTest`, plus les docs. Pas de revue.

## Comportement

- **C** : `-XX:MaxRAMPercentage=50` passe de `JAVA_TOOL_OPTIONS` à l'`ENTRYPOINT` (`java -XX:MaxRAMPercentage=50 -jar …`). Un `JAVA_TOOL_OPTIONS` redéfini (débogage, autres options) ne fait plus tomber le tas à 25 %. L'option de la ligne de commande l'emporte sur `JAVA_TOOL_OPTIONS` : pour changer le tas, on change `mem_limit`, le pourcentage suit.
- **D** : `management.health.diskspace.enabled: false` dans `application.yml` : un disque plein ne rend plus le conteneur `unhealthy` (le back n'écrit rien, D-55).

## Tests

`ActuatorTest` : aucun indicateur d'espace disque dans le contexte. Pour C, pas de test Java : build de l'image et lecture de `MaxHeapSize` dans un conteneur à `--memory=512m` avec `JAVA_TOOL_OPTIONS` redéfini (256 Mo attendus).
