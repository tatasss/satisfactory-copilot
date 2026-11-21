# CONTEXT — Satisfactory Copilot

Langage du domaine et décisions d'architecture. Chaque décision porte un identifiant `D-xx`
qu'on peut retrouver dans le code et dans `docs/adr/`.

## Glossaire

### Données du jeu (`copilot-domain`)
- **Item** : ressource brute, pièce ou fluide, identifié par son nom de classe du jeu (`Desc_Plastic_C`).
- **Recette** : transformation à 100 % d'horloge, réalisée dans une seule machine. Elle peut avoir plusieurs produits.
- **Recette alternative** : recette débloquée par un disque dur (schematic `EST_Alternate`).
- **ItemAmount** : quantité **par cycle** de recette.
- **Rate** : débit **par minute**, qui peut être négatif quand il s'agit d'un bilan net.
- **Ressource brute** : item extrait de la carte (minerais, eau, pétrole, gaz, SAM). Elle est identifiée explicitement par la native class `FGResourceDescriptor` et **ne se déduit pas** du graphe des recettes, car le Converter et l'Unpackage en produisent (D-09).
- **Sinkable** : l'item peut être détruit dans l'AWESOME Sink. C'est un attribut explicite de l'`Item`, distinct de `sinkPoints`. Il vaut vrai si et seulement si l'item est **solide et rapporte des points** (S2-2). Aucun fluide n'est sinkable.
- **Schematic** : déblocage du jeu (milestone, recherche MAM, alternative par disque dur…). Il rend disponibles une ou plusieurs recettes.
- **Progression** : l'ensemble des schematics débloqués par le joueur. Une recette est **disponible** si au moins un schematic débloqué la débloque.

### Solveur (`copilot-solver`, en conception)
- **Objectif** : débit cible d'un ou plusieurs items, par exemple 10 `Desc_Computer_C`/min.
- **Sous-produit** : produit secondaire d'une recette (ex. Heavy Oil Residue du Plastic). Le solveur peut le réutiliser dans la chaîne ou le laisser en surplus.
- **Plan de production** : la solution, c'est-à-dire un nombre de machines (fractionnaire) par recette retenue, présenté sous forme de **graphe de flux**.
- **Graphe de flux** : les nœuds sont des recettes ou des ressources, les arcs sont des débits d'items. C'est un graphe et non un arbre, parce que les boucles (recyclage, eau) et les sous-produits partagés existent.
- **Critère** : grandeur que le solveur cherche à minimiser (ressources pondérées, MW, machines…).
- **Poids de rareté** : coût attribué à une unité extraite d'une ressource brute. L'eau a un poids proche de 0.
- **Plafond** : débit maximal d'extraction d'une ressource brute.
- **λ (facteur d'échelle)** : fraction (ou multiple, en mode maximiser) de l'objectif effectivement atteinte (D-13, D-14).

## Décisions

| ID | Décision | Statut | ADR |
|----|----------|--------|-----|
| D-01 | Le solveur résout par **programmation linéaire**. Le plan est livré dès la première version sous forme de **graphe de flux** reconstruit depuis la solution LP (approche hybride). | Acceptée | [0001](docs/adr/0001-solveur-lp-et-graphe-de-flux.md) |
| D-02 | La fonction objectif est **multi-critères et configurable** par l'appelant. Critères candidats : ressources brutes pondérées par rareté, énergie (MW), nombre de machines. Le mode de combinaison reste à trancher (D-03). | Acceptée | — |
| D-03 | Les critères sont combinés de façon **lexicographique**. L'appelant les ordonne et on résout un LP par critère. L'optimum de chaque niveau est figé, avec une tolérance, sous forme de contrainte pour les niveaux suivants. | Acceptée | — |
| D-04 | **Politique de surplus configurable item par item** : `AUTORISÉ`, `INTERDIT` (bilan strict) ou `PÉNALISÉ`. Le défaut dépend de l'attribut **`Item.sinkable`** (révision de D-04, voir ci-dessous) : un item sinkable est `AUTORISÉ` et apparaît dans le plan comme « à sinker » avec ses points AWESOME ; un item non sinkable est `INTERDIT` et doit être consommé ou conditionné. | Acceptée (révisée) | — |
| D-05 | Les recettes que le solveur peut utiliser découlent de la **progression du joueur dès la v1**. Conséquence : `copilot-gamedata` doit modéliser les schematics et les recettes qu'ils débloquent, ce qu'il ne fait pas aujourd'hui (il ne lit les schematics que pour repérer les alternatives). Ce travail doit précéder le solveur. | Acceptée | — |
| D-06 | La progression du joueur peut être **lue depuis la sauvegarde** (`.sav`), via un adaptateur dédié `copilot-savegame`. Le domaine et le solveur ne manipulent qu'un `Set<SchematicId>` débloqués et ignorent d'où il vient. | Acceptée | — |
| D-07 | En v1, la progression est **saisie manuellement**, avec un preset « tout jusqu'au palier N ». `copilot-savegame` vient ensuite et ne bloque pas le solveur. | Acceptée | — |
| D-08 | Les plafonds de ressources brutes correspondent au **débit d'extraction réel** (foreuses, puits, extracteurs) lu dans la sauvegarde. Cela dépend de `copilot-savegame`, qui n'est pas en v1 (D-07). | Acceptée | — |
| D-08b | En v1, les **plafonds sont saisis** par l'appelant (`Map<ItemId, Rate>`). Pour une ressource non renseignée, on applique en repli une **table versionnée des maxima de la carte**, car les Docs.json ne décrivent pas la carte. La sauvegarde remplira plus tard le même contrat. | Acceptée | — |
| D-09 | `Item` porte un attribut explicite de **ressource brute**, dérivé de la native class `FGResourceDescriptor`. On ne le déduit **pas** du graphe des recettes, parce que le Converter et l'Unpackage produisent des ressources. L'extraction est modélisée de façon **mixte** : l'**eau** passe par une recette synthétique (Water Extractor, avec MW et une machine), tandis que les **minerais, le pétrole et les gaz** sont des sources sans coût, bornées par D-08b. Limite assumée : pour ces sources, les critères MW et machines ne comptent pas l'extraction. Implémenté à l'étape 2 : `Item.rawResource` et `GameCatalog.rawResources()` (E-05, 13 ressources réelles). | Acceptée | — |
| D-10 | La consommation électrique est portée par **`Recipe`**, sous forme d'un **intervalle [min, max] MW**. Pour une machine fixe, min = max = la puissance de la machine. Pour une machine variable, on prend constant et constant + factor (moyenne en jeu : constant + factor/2). L'appelant choisit sur quoi optimiser (min, moyenne ou max). `Machine` garde sa puissance nominale à titre informatif. | Acceptée | — |
| D-11 | Le LP reste **continu** (nombre de machines fractionnaire). Pour chaque recette, le plan affiche la valeur exacte **et** une proposition « ⌈n⌉ machines à x % d'horloge », avec un underclock uniforme qui donne le même débit total. Remarque : en jeu, la puissance varie plus que linéairement avec l'horloge (exposant ≈ 1,32). La puissance calculée par le LP est donc un majorant de celle de la proposition sous-cadencée. | Acceptée | — |
| D-12 | Le moteur LP est **ojAlgo** : pur Java, sans dépendance native, capable de LP et de MILP. Il n'est utilisé que dans `copilot-solver`. | Acceptée | — |
| D-13 | Quand l'objectif est **infaisable**, le solveur résout un second LP qui maximise un **facteur d'échelle uniforme** λ ∈ [0, 1] appliqué à toutes les cibles. Il renvoie le plan à λ·objectif, accompagné des **goulots** : les contraintes saturées (plafonds de ressources, bilans stricts de surplus). Une recette indisponible n'apparaît pas comme contrainte saturée dans le LP. Signaler « telle recette aurait débloqué l'objectif » demanderait une analyse à part, hors v1. | Acceptée | — |
| D-14 | L'objectif est un ensemble de **cibles** `Map<ItemId, Rate>`, partageant ressources et sous-produits. Il y a deux modes : **fixe** (atteindre les débits) et **maximiser** (même LP que D-13, avec λ non borné : « combien au maximum avec mes plafonds ? »). | Acceptée | — |
| D-15 | Ordre des travaux : **1) robustesse de l'adaptateur** (correctifs de la revue du 2026-11-21 : fail-loud sur catalogue vide, doublons d'items, `Amount` non entier, débordement, ordre déterministe, tests manquants) → **2) enrichissement du domaine** (ressource brute, eau synthétique, `sinkable`, puissance [min, max], schematics et déblocages) → **3) `copilot-solver`**. | Acceptée | — |
| D-16 | Mitigation de R-01 : un **vérificateur de plan indépendant du LP** fait partie du contrat du solveur. Il tourne sur chaque plan produit et recalcule les bilans depuis le `GameCatalog` (cibles, plafonds, politique de surplus). Il est complété par des **tests de référence** sur des chaînes calculées à la main, dès la tranche 1 de R-05. | Acceptée | — |

> **Révision de D-04** : la forme de l'item ne suffit pas à savoir s'il est sinkable. `sinkPoints` seul n'est pas un bon signal (l'eau vaut 5 points mais n'est pas sinkable). L'adaptateur dérive donc un attribut `sinkable`.
>
> **Correction (S2-2, étape 2, 2026-11-21)** : la règle « radioactif ⇒ non sinkable » de cette révision était fausse. Les données réelles la contredisent : le minerai d'uranium (35 pts), les cellules d'uranium (147) et les barres de combustible nucléaire et de plutonium ont des points. La règle retenue est **solide ET `sinkPoints` > 0**. Elle est cohérente avec les 195 items réels : déchets, plutonium, ficsonium, power slugs, pièces de créatures et baies ont 0 point. Le domaine garantit qu'un fluide n'est jamais sinkable (`Item`).

## Premortem — copilot-solver (2026-11-21)

Scénario de départ : six mois plus tard, le solveur produit des plans faux, ou n'a jamais été livré.
Seuls les risques à probabilité **et** impact élevés bloquent. Les autres sont des **risques acceptés**,
que la revue de code devra vérifier.

| # | Cause | Catégorie | Proba | Impact | Mitigation |
|---|-------|-----------|-------|--------|------------|
| R-01 | **Plans faux non détectés.** Les tests ne vérifient le solveur que contre lui-même, donc un mauvais signe dans la matrice ou une conversion par cycle/par minute inversée passe inaperçu. | Oracles | Élevée | Élevé | **Levé par D-16.** (a) Un **vérificateur de plan indépendant** du LP, qui recalcule le bilan de chaque item à partir des seules recettes du `GameCatalog` et contrôle cibles, plafonds et surplus. Il tourne sur chaque plan produit, y compris en test. (b) Des **tests de référence** sur des chaînes calculées à la main : Plastic + Heavy Oil Residue, la boucle Recycled Plastic ↔ Rubber, 10 Computers en recettes standard. |
| R-02 | **LP non borné en mode maximiser** (D-14). Si une cible peut être produite sans ressource plafonnée (eau illimitée, ressource sans plafond, `Recipe_QuantumEnergy_C` sans ingrédient), λ tend vers l'infini. | Boundary | Élevée | Moyen | Traiter explicitement le statut `UNBOUNDED` d'ojAlgo et renvoyer « illimité : aucune ressource plafonnée ne contraint X ». Ajouter un test dédié. |
| R-03 | **Instabilité numérique du lexicographique** (D-03). Avec une tolérance trop serrée, le niveau 2 devient infaisable ; avec des optimums dégénérés, deux exécutions donnent des plans différents. | Boundary, Mutation | Moyenne | Élevé | Tolérance relative propre au solveur (point ouvert), ordre déterministe des lignes et des colonnes (correctif de D-15), test de reproductibilité : même entrée → même plan. |
| R-04 | **Schematics ambigus** (D-05). Les schematics « Custom », « Tutorial » et événementiels (FICSMAS) débloquent des recettes, dont les conversions du Converter, sans palier clair, si bien que la saisie manuelle les inclut ou les exclut au hasard. | Oracles | Moyenne | Élevé | Classer explicitement chaque type de schematic dans l'adaptateur et exclure les événements par défaut. Le preset « jusqu'au palier N » doit documenter son traitement de Custom et de la MAM. **Précision (revue de T3)** : les schematics « Custom » qui portent des recettes sont pour la plupart **accordés** par une milestone ou une recherche (130 liens `BP_UnlockSchematic_C`), et ils héritent donc de son palier. Le palier (`mTechTier`) n'a de sens que pour les milestones. Le preset part des milestones jusqu'au palier N, ajoute les schematics qu'elles accordent (fermeture transitive), puis les schematics de démarrage qu'aucun n'accorde, comme `Schematic_StartingRecipes_C`. |
| R-05 | **Le périmètre v1 ne sort jamais** : multi-critères, intervalles de puissance, politique par item, schematics, graphe et λ, pour un projet solo. | Unnecessary Complexity | Moyenne | Élevé | Découper la v1 en tranches verticales, chacune livrable : (1) un critère, cibles fixes, surplus par défaut ; (2) lexicographique ; (3) D-13 et D-14 ; (4) puissance [min, max]. |
| R-06 | **Format du `.sav` qui change à chaque patch** (D-06). | Failure & Recovery | Élevée | Moyen | Accepté. D-07 évite que cela bloque la v1. Le parseur doit échouer bruyamment, comme `UnrealStructParser`. |
| R-07 | **Table des maxima de la carte périmée** après un patch (D-08b). | Oracles | Moyenne | Moyen | Accepté. La table porte la version du jeu, et `RealGameDataTest` vérifie que chaque ressource brute du catalogue y figure. |
| R-08 | **Critères MW et machines biaisés** parce que l'extraction des minerais n'a pas de coût (D-09). | Oracles | Élevée | Faible | Accepté et documenté dans le plan affiché (« hors extraction »). |
| R-09 | **Cycles du graphe de flux** (D-01) : boucle infinie ou double comptage à l'affichage. | Boundary | Moyenne | Moyen | Construire le graphe à partir des coefficients **nets** par recette, avec un seul helper partagé par le LP et le graphe. Parcours protégés contre les cycles, et test sur la boucle de recyclage. |
| R-10 | **Décisions non tracées** : le code dérive de D-xx sans qu'on le voie. | Decision Coverage | Faible | Moyen | Mentionner `D-xx` dans la Javadoc des classes qui implémentent une décision. |
| R-11 | **Dépendance ojAlgo** : version ou licence non vérifiées. | Dependency Legitimacy | Faible | Faible | Vérifier la version publiée et la licence au moment d'écrire le POM. |

## Points ouverts
- **Sources libres et surplus (revue de T2, étape 2)** : les ressources brutes solides sont sinkables, donc leur surplus est autorisé par défaut (D-04). Combiné à des sources libres sans coût (D-09), cela rend le LP dégénéré sous les critères MW et machines : il peut extraire jusqu'au plafond puis sinker. Il faudra interdire par défaut le surplus des sources libres, ou leur donner un petit coût, dans la spec du solveur.
- **Items sans source (revue de T2)** : certains items ne sont ni des ressources brutes ni produits par une recette automatisée, mais sont consommés par certaines recettes : power slugs, pièces de créatures, biomasse, WAT1 et WAT2. Une cible qui en dépend est infaisable, et D-13 n'a pas de goulot parlant à signaler. La spec du solveur doit nommer cette catégorie (dérivable : aucune recette ne les produit et ce ne sont pas des ressources brutes) et dire comment l'infaisabilité est rapportée.
- Tolérance utilisée pour figer chaque niveau lexicographique (D-03) : fixe ou configurable, et quelle valeur. Elle doit être cohérente avec la tolérance d'ojAlgo, pas avec `Rate.TOLERANCE` (1e-9, trop serré pour un LP).
- Source des **poids de rareté** (D-02). Hypothèse à valider : poids = 1 / maximum de la carte, tiré de la table de D-08b.
- Comment présenter un cycle du graphe de flux (D-01) dans une vue en arbre.
