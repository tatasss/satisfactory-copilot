# Spec : liens du graphe et réajustement au redimensionnement

Branche : `feat/graph-links-resize`, depuis `master`. Décisions : D-87 et D-88 (CONTEXT.md). Traite deux points ouverts de la vue Graphe (2026-11-28) : les libellés de liens qui se chevauchent et l'absence de réajustement au redimensionnement de la fenêtre. Rien ne change côté Java ni dans le contrat REST.

## Liens qui se chevauchent (D-87)

### Cause

`layoutPlan` donne à dagre la taille de chaque libellé (`labelpos: 'c'`), et dagre calcule pour chaque lien un tracé qui passe par la place réservée au libellé. Ce tracé était jeté : Foblex refaisait ses propres chemins à angles droits entre les connecteurs et posait le libellé au milieu de son chemin. Sur les plans denses et les boucles (eau des lingots d'aluminium), les libellés se superposaient.

### Comportement

- `GraphEdge` reçoit `waypoints`, les points intermédiaires du tracé de dagre (sans les deux bouts, qui sont sur le bord des nœuds), et `labelBox`, la place réservée au libellé (coin haut gauche et taille). Les deux sont décalés de la même origine que les nœuds.
- Chaque lien reçoit `<f-connection-waypoints [waypoints] [visibility]="false">`. Le lien reste `fType="segment"`.
- **Coudes calculés par `layoutPlan`** : entre deux points successifs du tracé (connecteur de sortie, points de dagre, connecteur d'entrée) qui ne sont pas alignés, le lien fait un Z dont la partie transversale passe au milieu de l'espace libre entre leurs deux rangs (`RankGaps`, d'après les boîtes des nœuds et des libellés). Tout le tracé est donc fait de segments horizontaux et verticaux que Foblex suit tels quels.
- Le libellé est rendu comme un **nœud Foblex sans connecteur** (`fNode`, `fNodeSize` = la place réservée, texte centré), posé exactement à la position calculée par dagre. Le centre de cette place est un point de passage du lien : le lien passe sous son libellé.
- La boîte du graphe (`width`, `height` et son origine) englobe les nœuds, les libellés et les points de passage.
- Dans la mini-carte, les libellés portent la classe `edge-label-node` (`fMinimapClass`) et sont masqués.

### Écarts avec la spec validée

La spec plaçait le libellé dans le lien (`fConnectionContent`) à une fraction `labelPosition` de son tracé, calculée à angles droits. La vérification sur un plan dense (Superordinateur, 60 /min, toutes les alternatives : 26 liens) a montré un chevauchement restant : Foblex repousse un contenu de lien trop proche d'un bout (« edge guard » de `PolylineContentPlace`). Sur un lien qui tourne juste avant son nœud d'arrivée, un libellé long reculait alors d'environ 80 px et passait sur son voisin. Le repli prévu par la spec, des libellés rendus comme des nœuds, est donc retenu. Avantage en plus : l'ajustement à l'écran de Foblex, qui ne mesure que les nœuds, englobe maintenant les libellés.

Les coudes calculés viennent du second avis Opus. Laissé seul entre deux points de passage, Foblex choisit le chemin au moins de virages : en forme de L, il longe alors la colonne où dagre empile les libellés d'un rang et passe sous ceux des autres liens. Mesure sur le Superordinateur en vertical : 9 liens sur 26 sous un libellé étranger. Des liens droits (`fType="straight"`) ramenaient ce nombre à 1 en horizontal, mais arrivaient au connecteur par une diagonale raide. Avec les coudes : 0. Le coude se place au milieu de l'espace libre entre deux rangs, et non entre deux points : un nœud factice de dagre est au centre d'une colonne de libellés parfois plus large que l'espace entre les rangs.

## Réajustement au redimensionnement (D-88)

- Un `ResizeObserver` surveille la zone du graphe. Quand sa largeur ou sa hauteur (arrondies au pixel) change, `fit()` est rappelée 150 ms après le dernier changement : un seul recadrage quand on fait glisser le bord de la fenêtre.
- Le premier signal de l'observateur, qui donne la taille initiale, ne réajuste pas : `(fFullRendered)` l'a déjà fait (D-47).
- Cela couvre la fenêtre redimensionnée, le passage sous 600 px (zone de 480 à 360 px de haut) et la rotation d'un téléphone. La mini-carte est décidée de nouveau à chaque réajustement (D-43).
- On réajuste toujours, même après un zoom ou un déplacement de l'utilisateur. Repérer un geste de l'utilisateur obligerait à séparer nos changements de vue des siens dans `fCanvasChange`, ce qui est fragile pour un cas rare.
- L'observateur est coupé et le délai annulé à la destruction du composant.

## Tests

- `plan-layout.spec.ts` : sur quatre plans (ordinateur, ressource à cinq sorties, boucle, lien long à travers une colonne de libellés larges) et dans les deux orientations, chaque segment du tracé complet est horizontal ou vertical et ne traverse ni un libellé ni un nœud étrangers ; chaque lien a des points de passage dans le graphe, dans les deux orientations ; un lien en avant passe entre la sortie de son départ et l'entrée de son arrivée ; le lien de retour d'une boucle contourne par des points de passage entre les deux nœuds ; le centre du libellé est un point de passage ; aucun libellé ne chevauche un autre libellé ni un nœud ; la place du libellé grandit avec son texte ; la boîte du graphe est celle des nœuds, des libellés et des points de passage.
- `plan-graph.spec.ts` : les libellés sont des nœuds hors des liens, à la taille réservée, et chaque lien a ses points de passage ; avec un `ResizeObserver` déclenchable à la main, un changement de taille réajuste une fois après le délai, le premier signal et une taille inchangée ne réajustent pas, rien ne se passe après la destruction.

## Vérification dans le navigateur (vraies données)

Mesure des rectangles rendus (libellés contre libellés et contre nœuds, texte tronqué) et des tracés (échantillonnés tous les 2 px : passage sous un libellé étranger, traversée d'un nœud étranger) :

| Plan | Orientation | Liens | Libellés qui se chevauchent | Liens sous un libellé étranger | Nœuds traversés |
|------|-------------|-------|-----------------------------|--------------------------------|-----------------|
| Lingot d'aluminium 60 /min | horizontale et verticale | 12 | 0 | 0 | 0 |
| Superordinateur 60 /min, toutes les alternatives | horizontale et verticale | 26 | 0 (1 avec la fraction le long du lien) | 0 (9 en vertical sans les coudes) | 0 |

Redimensionnement de 1600 à 560 px de large, après un zoom manuel à 0,81 : le graphe est recadré (échelle 0,30), la zone passe à 486 × 360 px et rien n'en sort.

## Limites

- La largeur réservée à un libellé est estimée (7 px par caractère, Roboto Mono) : une police plus large déborderait de sa place. Aucun texte tronqué mesuré sur les deux plans.
- Deux liens peuvent partager un segment de trait dans l'espace entre deux rangs (embranchement), sans que leurs libellés se touchent.
- Une barre de défilement de la page qui apparaît ou disparaît change la largeur de la zone et réajuste le graphe, ce qui efface un zoom de l'utilisateur (second avis Opus) : corrigé par D-89, `scrollbar-gutter: stable`.
