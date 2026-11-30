# Points ouverts — Client (`copilot-web`)

- **Police d'icônes de 4 Mo** (D-66, v2) : `material-symbols` est une police variable complète, téléchargée une fois puis gardée un an (D-67). Au premier chargement sur un réseau lent, les icônes restent invisibles jusqu'à 3 s (`font-display: block`). Piste : un sous-ensemble des icônes utilisées, ou des SVG.
- **Tableau de bord : limites du back non anticipées** (revue de `feat/factory-dashboard-web`) : le client n'empêche pas un relevé de plus de 50 000 machines ou de 16 Mo ; le joueur reçoit alors le message du back (400 ou 413) sans autre piste. Une partie réelle de 165 machines pèse 46 Ko.
- **Import de la progression : alternatives cumulées** (D-122) : importer une seconde sauvegarde ajoute ses alternatives à celles déjà cochées, sans retirer celles de la première ; le résumé ne le dit pas.
