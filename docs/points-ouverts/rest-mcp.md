# Points ouverts — REST et MCP

- **Recherches du MAM (D-94 à D-101)** :
  - **Noms des arbres toujours en français** (D-96, revue Opus) : avec `COPILOT_GAME_DATA_LOCALE=en-US`, « Soufre » côtoie des recherches et des recettes en anglais (correction prévue, lot G).
  - **Tri dans un arbre non testé sur la fixture** (revue Opus) : la fixture n'a qu'une recherche par arbre proposé ; le tri par nom puis id et la place d'« Autres » ne sont testés que sur `MamTree` et sur les vraies données. À ajouter avec la prochaine évolution de la fixture (v2).

- **MAXIMISE (D-73, D-75)** :
  - **Marge de D-75 vérifiée sur 8 cas seulement** (`RealGameLimitsTest`, ceux qui rompaient à 1e9) : le balayage des 182 items du solveur ne tourne qu'aux maxima de la carte. Un plafond proche de 1e9 pouvait donner `UNBOUNDED` (et le 422 `unbounded-plan` du REST) avec le conseil d'ajouter un plafond qui existe déjà ; borné à 1e6 depuis D-75, le cas n'est pas réexaminé (correction prévue, lot F : balayage à 1e6).

- **Fichier de structure de nom fixe** (D-113, revue Dylan Dog) : `en-US.json` reste cherché sous ce nom exact ; sous Linux, un dossier qui n'a que `en-us.json` donne « introuvable », alors que ce nom est accepté comme fichier de langue (correction prévue, lot A).
