# Décisions — Satisfactory Copilot

Une décision par fichier, `D-xx.md`, identifiant inchangé (cité tel quel dans le code). L'index d'une ligne par
décision est dans [`CONTEXT.md`](../../CONTEXT.md) ; les ADR sont dans [`adr/`](../adr/). Une nouvelle décision crée
son fichier et sa ligne d'index.

## Sections d'origine

### Domaine et solveur (D-01 à D-16)

[D-01](D-01.md), [D-02](D-02.md), [D-03](D-03.md), [D-04](D-04.md), [D-05](D-05.md), [D-06](D-06.md), [D-07](D-07.md), [D-08](D-08.md), [D-08b](D-08b.md), [D-09](D-09.md), [D-10](D-10.md), [D-11](D-11.md), [D-12](D-12.md), [D-13](D-13.md), [D-14](D-14.md), [D-15](D-15.md), [D-16](D-16.md).

### Application REST (`copilot-app`, roundtable du 2026-11-27, D-17 à D-27)

Adaptateur entrant Spring Boot. Le domaine, le solveur et `copilot-gamedata` ne dépendent jamais de Spring.
Maquette de référence : `docs/design/maquette-v1.pdf` (vues Graphe et Tableau d'un même plan).

[D-17](D-17.md), [D-18](D-18.md), [D-19](D-19.md), [D-20](D-20.md), [D-21](D-21.md), [D-22](D-22.md), [D-23](D-23.md), [D-24](D-24.md), [D-25](D-25.md), [D-26](D-26.md), [D-27](D-27.md).

### Client Angular (`copilot-web`, roundtable du 2026-11-27, D-28 et suivantes)

[D-28](D-28.md), [D-29](D-29.md), [D-30](D-30.md), [D-31](D-31.md), [D-32](D-32.md), [D-33](D-33.md), [D-34](D-34.md), [D-35](D-35.md), [D-36](D-36.md), [D-37](D-37.md).

### Vue Graphe du plan (`copilot-web`, roundtable du 2026-11-27, D-38 et suivantes)

[D-38](D-38.md), [D-39](D-39.md), [D-40](D-40.md), [D-41](D-41.md), [D-42](D-42.md), [D-43](D-43.md), [D-44](D-44.md), [D-45](D-45.md), [D-46](D-46.md), [D-47](D-47.md), [D-48](D-48.md).

### Conteneurisation (roundtable du 2026-11-28, D-49 et suivantes)

[D-49](D-49.md), [D-50](D-50.md), [D-51](D-51.md), [D-52](D-52.md), [D-53](D-53.md), [D-54](D-54.md), [D-55](D-55.md), [D-56](D-56.md), [D-57](D-57.md).

### Serveur MCP (roundtable du 2026-11-28, D-58 et suivantes)

[D-58](D-58.md), [D-59](D-59.md), [D-60](D-60.md), [D-61](D-61.md), [D-62](D-62.md), [D-63](D-63.md), [D-64](D-64.md), [D-65](D-65.md), [D-111](D-111.md), [D-113](D-113.md).

### Finitions du client et du front (roundtable du 2026-11-28, D-66 et suivantes)

Quatre points ouverts de `CONTEXT.md` traités ensemble, branche `feat/web-polish` partie de `master`. D-58 à D-65 sont pris par le serveur MCP (`feat/mcp-server`).

[D-66](D-66.md), [D-67](D-67.md), [D-68](D-68.md), [D-69](D-69.md).

### MAXIMISE dans le REST et le front, graphe (D-70 à D-93)

Texte repris de l'index de `CONTEXT.md` (2026-11-29), où il était seul. Specs : [`spec-rest-maximise.md`](../spec-rest-maximise.md), [`spec-web-maximise.md`](../spec-web-maximise.md), [`spec-web-graph-links.md`](../spec-web-graph-links.md).

[D-70](D-70.md), [D-71](D-71.md), [D-72](D-72.md), [D-73](D-73.md), [D-74](D-74.md), [D-75](D-75.md), [D-76](D-76.md), [D-77](D-77.md), [D-78](D-78.md), [D-79](D-79.md), [D-80](D-80.md), [D-81](D-81.md), [D-82](D-82.md), [D-83](D-83.md), [D-84](D-84.md), [D-85](D-85.md), [D-86](D-86.md), [D-87](D-87.md), [D-88](D-88.md), [D-89](D-89.md), [D-90](D-90.md), [D-91](D-91.md), [D-92](D-92.md), [D-93](D-93.md).

### Recherches du MAM (roundtable du 2026-11-29, D-94 et suivantes)

Point ouvert « Recherches du MAM inaccessibles par l'API ». Sur les vraies données : 120 recherches du MAM, dont 13 de FICSMAS (événement) ; `mSchematicDependencies` et `mSubCategories` sont vides pour toutes, aucun lien parent : la forme des arbres n'est pas dans les fichiers du jeu.

[D-94](D-94.md), [D-95](D-95.md), [D-96](D-96.md), [D-97](D-97.md), [D-98](D-98.md), [D-99](D-99.md), [D-100](D-100.md), [D-101](D-101.md), [D-102](D-102.md), [D-103](D-103.md), [D-104](D-104.md), [D-105](D-105.md), [D-106](D-106.md), [D-107](D-107.md), [D-108](D-108.md), [D-109](D-109.md), [D-110](D-110.md), [D-112](D-112.md).

### Tableau de bord des usines (roundtable du 2026-11-30, D-114 et suivantes)

Tableau de bord alimenté par la sauvegarde, sans saisie manuelle. Faisabilité vérifiée le 2026-11-30 sur une vraie partie (`docs/extension.md`) : 11 982 objets lus en 0,3 s, 136 machines et extracteurs avec recette, horloge et productivité mesurée ; la ressource des foreuses n'est qu'une référence au nœud de la carte.

[D-114](D-114.md), [D-115](D-115.md), [D-116](D-116.md), [D-117](D-117.md), [D-118](D-118.md), [D-119](D-119.md), [D-120](D-120.md), [D-121](D-121.md), [D-122](D-122.md), [D-123](D-123.md), [D-124](D-124.md), [D-125](D-125.md).

### Assistant de « Mon usine » (roundtable du 2026-12-01, D-126 et suivantes)

Un chat de diagnostic dans « Mon usine », qui lit le rapport d'usine et appelle les outils du copilote par l'API Claude. Branche `feat/assistant-usine`.

[D-126](D-126.md), [D-127](D-127.md), [D-128](D-128.md), [D-129](D-129.md), [D-130](D-130.md), [D-131](D-131.md), [D-132](D-132.md), [D-133](D-133.md), [D-134](D-134.md), [D-135](D-135.md), [D-136](D-136.md), [D-137](D-137.md), [D-138](D-138.md).
