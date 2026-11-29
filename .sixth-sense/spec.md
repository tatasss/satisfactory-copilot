# Spec — Dossier des données : structure à la casse près, dossier vide (feat/catalog-docs-dir)

- Statut : **validée le 2026-11-29** (lots A et B de `.sixth-sense/specs/conclude-open-points.md`)
- Depuis `docs/conclude-open-points` @ `1e66872` (pas encore sur `master`), pour éviter un conflit sur `docs/points-ouverts/`.
- **Petite tâche** : `DocsDirectoryCatalogSource` et son test, plus les docs. Pas de revue.

## Comportement

- **A** : `en-US.json` est trouvé comme le fichier de langue (D-113) : le nom exact s'il existe, sinon l'unique fichier de ce nom à la casse près (`en-us.json` sous Linux) ; plusieurs : erreur qui les nomme, avec la correction du dossier.
- **B** : un dossier qui existe mais ne contient aucun fichier donne « Le dossier … (réglage) est vide : les fichiers du jeu n'y sont pas. », avec la correction du dossier, au lieu de « en-US.json introuvable » (Docker Desktop crée un dossier vide sur un chemin absent).
- Le dossier n'est listé qu'une fois.

## Tests

`DocsDirectoryCatalogSourceTest` : la fixture dont la structure s'appelle `en-us.json` se charge ; un dossier vide donne le message « est vide » et l'action du dossier. Les tests de démarrage existants (`StartupCatalogSourceTest`, MCP) restent verts.
