# Points ouverts — Client (`copilot-web`)

- **Police d'icônes de 4 Mo** (D-66, v2) : `material-symbols` est une police variable complète, téléchargée une fois puis gardée un an (D-67). Au premier chargement sur un réseau lent, les icônes restent invisibles jusqu'à 3 s (`font-display: block`). Piste : un sous-ensemble des icônes utilisées, ou des SVG.
- **Tableau de bord : limites du back non anticipées** (revue de `feat/factory-dashboard-web`) : le client n'empêche pas un relevé de plus de 50 000 machines ou de 16 Mo ; le joueur reçoit alors le message du back (400 ou 413) sans autre piste. Une partie réelle de 165 machines pèse 46 Ko.
- **Import de la progression : alternatives cumulées** (D-122) : importer une seconde sauvegarde ajoute ses alternatives à celles déjà cochées, sans retirer celles de la première ; le résumé ne le dit pas.
- **Impression de « Mon usine »** (`feat/factory-sections`) : la mise en page imprimée (noir sur blanc, bilan complet, commandes masquées) n'est pas vérifiée dans un vrai navigateur.
- **Bilan : hauteur de ligne** : la hauteur d'une ligne est prise sur la première ligne du tableau ; un nom d'item qui passe à la ligne la fausse et le tableau peut alors défiler.
- **Bilan : mesure absente** : sans `ResizeObserver` (ou avant la première mesure) le tableau reste à 15 lignes par page (`DEFAULT_ROWS_PER_PAGE`) ; une zone de hauteur nulle (panneau replié) garde la taille d’avant.
- **Bilan : page demandée non plafonnée en mémoire** : `requestedPage` n'est ramenée à la dernière page qu'à l'affichage (`pageIndex`) ; elle peut rester plus grande que le nombre de pages après un filtre ou un nouveau bilan.
- **Accordéon sans `:has`** : la hauteur de la page (`app.scss`) et la gouttière (`styles.scss`) reposent sur `:has` ; sans lui, pas de repli, la fenêtre défile comme avant et le panneau ouvert n’a plus de hauteur définie.
- **Zone du haut sans hauteur maximale** : `.top` (dépôt et bandeau d'erreur) n'a pas de hauteur maximale ; un long message d'erreur pousse les sections vers le bas.
- **Accordéon : mise en page non vérifiée dans un navigateur** (`feat/factory-accordion`) : la hauteur du panneau ouvert (flex et grille de Material, `::ng-deep` sur ses éléments internes), le seuil bas de 482 px et l'impression de tous les panneaux ne se testent pas sous jsdom.
- **Accordéon : mesure du bilan pendant l'animation** : le `ResizeObserver` du bilan recalcule à chaque image de l'ouverture du panneau (225 ms), le tableau change donc de taille de page pendant l'animation ; seul `prefers-reduced-motion` la supprime.
- **Accordéon : titres de section** : il n'y a plus de titres de section pour naviguer au lecteur d'écran ; les en-têtes Material sont des `role="button"`.
- **Accordéon : corps défilant sans contrôle focalisable** : le corps d'une section qui défile (Électricité) n'a aucun contrôle focalisable, donc pas de défilement au clavier.
- **Accordéon : transition flex instantanée** : le passage de `flex: 1 1 0` à `flex: none` entre deux sections n'est pas animé (seule l'enveloppe du contenu l'est).
- **Accordéon : retour sur `/usine`** : revenir sur l'écran rouvre le bilan et remet sa recherche à zéro.
