# Spec — Noms des arbres du MAM dans la langue des données (feat/mam-tree-english)

- Statut : **validée le 2026-11-29** (lot G de `.sixth-sense/specs/conclude-open-points.md`)
- Depuis `feat/maximise-sweep-1e6` @ `b53f804` (pas encore sur `master`).
- **Petite tâche** : `MamTree`, `CatalogQueries.MamTreeResearch`, `MamTreeDto`, `CopilotTools`, leurs tests, plus les docs. Pas de revue.

## Comportement

- `MamTree` porte un nom français et un nom anglais, écrits à la main (Sulfur, Caterium, Quartz, Mycelia, Power Slugs, Nutrients, Alien Technology, Alien Organisms, Other). `label(Locale)` rend le français pour une langue `fr`, l'anglais pour toute autre (les fichiers du jeu dans une autre langue sont plus proches de l'anglais que du français). `label()` sans langue disparaît, pour qu'aucun adaptateur n'oublie la langue.
- `CatalogQueries.MamTreeResearch` gagne `name`, le nom de l'arbre dans la langue du catalogue (`CatalogSource.locale()`) ; le REST (`MamTreeDto.name`) et le MCP (`name`) le reprennent. Contrat inchangé.

## Tests

`MamTreeTest` : `label(fr)` = « Soufre », `label(en-US)` = « Sulfur », `label(de)` = « Sulfur », « Autres » / « Other ». `CatalogQueriesTest` : avec une source en `en-US`, l'arbre du soufre s'appelle « Sulfur ». Les tests REST et MCP existants (français) restent verts.
