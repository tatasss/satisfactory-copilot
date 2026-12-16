# Spec — Sentinelle de l'échelle de λ (T7) après ojAlgo 58.1.0 (feat/t7-ladder-sentinel)

- Statut : **validée le 2026-12-16** (demande directe de l'utilisateur : « corrige T7 »)
- Depuis `master` @ `3011c3c`. Petite tâche, sans logique métier : pas de roundtable ni de revue.

## Objectif

En ojAlgo 58.1.0, le cas réel de T7 ({AluminaSolution 10⁷, PackagedNitrogenGas 10⁻³}, tier 9 et alternatives, [MACHINES, POWER], base AVERAGE) aboutit au premier palier : λ = 0,0051480, comme en base MIN, alors qu'en 58.0.0 le niveau POWER rompait aux deux premiers paliers et l'échelle descendait à 0,0050965 (−1 %). Le test réel passe encore (tolérance de 2 %) mais ne vérifie plus la descente : en faire une sentinelle, et retirer des points ouverts le « cas connu » qui n'existe plus.

## Fichiers

- `RealGameSolverTest` : `the_scale_ladder_steps_down_when_a_later_level_breaks_down_numerically` devient une sentinelle : λ en AVERAGE égal à λ en MIN (premier palier, 10⁻⁹ relatif), plan partiel vérifié. Un échec signale le retour de la rupture (rejouer le cas avant de conclure si ojAlgo ou les données ont changé). La descente reste couverte par `ScaleLadderTest` (essais simulés).
- `docs/points-ouverts/conception.md`, **λ cédé pour un critère secondaire (T7)** : plus de cas réel connu depuis 58.1.0 (1 % perdu en 58.0.0) ; le risque reste (jusqu'à 90 % au palier 0,1).
- `docs/points-ouverts/solveur.md`, **Échelle de λ (T7)** : la descente n'est plus exercée sur les vraies données.

## Tests

Le test modifié, en 58.1.0 (vert) et en 58.0.0 (rouge attendu), puis `./mvnw -q verify` avec et sans `SATISFACTORY_DOCS_DIR`.
