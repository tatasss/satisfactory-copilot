# Points ouverts — Client (`copilot-web`)

- **Police d'icônes de 4 Mo** (D-66, v2) : `material-symbols` est une police variable complète, téléchargée une fois puis gardée un an (D-67). Au premier chargement sur un réseau lent, les icônes restent invisibles jusqu'à 3 s (`font-display: block`). Piste : un sous-ensemble des icônes utilisées, ou des SVG.
- **Tableau de bord : limites du back non anticipées** (revue de `feat/factory-dashboard-web`) : le client n'empêche pas un relevé de plus de 50 000 machines ou de 16 Mo ; le joueur reçoit alors le message du back (400 ou 413) sans autre piste. Une partie réelle de 165 machines pèse 46 Ko.
- **Import de la progression : alternatives cumulées** (D-122) : importer une seconde sauvegarde ajoute ses alternatives à celles déjà cochées, sans retirer celles de la première ; le résumé ne le dit pas.
- **Impression de « Mon usine »** (`feat/factory-sections`) : la mise en page imprimée (noir sur blanc, bilan complet, commandes masquées) n'est pas vérifiée dans un vrai navigateur.
- **Bilan : hauteur de ligne** : la hauteur d'une ligne est prise sur la première ligne du tableau ; un nom d'item qui passe à la ligne la fausse et le tableau peut alors défiler.
- **Bilan : mesure nulle** : sur une mesure nulle (zone masquée, `ResizeObserver` absent) le tableau retombe sur 15 lignes par page (`DEFAULT_ROWS_PER_PAGE`).
- **Bilan : page demandée non plafonnée en mémoire** : `requestedPage` n'est ramenée à la dernière page qu'à l'affichage (`pageIndex`) ; elle peut rester plus grande que le nombre de pages après un filtre ou un nouveau bilan.
- **Sections plein écran sans `:has`** : la hauteur de la page (`app.scss`) et la gouttière (`styles.scss`) reposent sur `:has` ; sans lui, pas de repli, la fenêtre défile comme avant et les sections n'ont plus de hauteur définie.
- **Zone du haut sans hauteur maximale** : `.top` (dépôt et bandeau d'erreur) n'a pas de hauteur maximale ; un long message d'erreur pousse les sections vers le bas.
- **Molette hors de la zone de défilement** : la molette n'a aucun effet au-dessus de la barre de dépôt et de la barre du haut, seule la zone des sections défile.
- **Sommaire : cibles de 24 px** : les points du sommaire font 24 px, petits au doigt (WCAG 2.2 AA tolère 24 px, pas le confort tactile de 44 px).
