# Spec — Étape 3 : `copilot-solver` (D-15, étape 3)

- Statut : **validée le 2026-11-21**
- Branche : `feat/solver` (depuis `master` @ `466309e`, PR #2 mergée)
- Specs précédentes : `.sixth-sense/specs/etape-1-robustesse.md`, `.sixth-sense/specs/etape-2-enrichissement.md`
- Sources :
  - `CONTEXT.md` : D-01 à D-16 et R-01 à R-11 ;
  - les points ouverts de `CONTEXT.md` et les notes de revue de l'étape 2 ;
  - le relevé des données réelles du 2026-11-21.

## Objectif

Calculer un **plan de production** pour un objectif, par exemple 10 `Desc_Computer_C`/min, à partir du `GameCatalog`. Le calcul tient compte :
- de la progression du joueur ;
- des plafonds d'extraction ;
- de la politique de surplus.

Le plan est **vérifié indépendamment** du LP (D-16) et présenté sous forme de **graphe de flux** (D-01).

## Décisions prises (2026-11-21)

| ID | Décision |
|----|----------|
| S3-1 | La spec couvre les **4 tranches** de R-05. Elles sont implémentées une par une, avec revue et commit à chaque tranche. |
| S3-2 | Le critère de la tranche 1 est **les ressources pondérées** : minimiser Σ extraction × poids, avec **poids = 1 / maximum de la carte**. La **table versionnée des maxima de la carte** (D-08b) est livrée en tranche 1, avec ses sources. |
| S3-3 | La **progression vit dans le domaine**, sous forme de calcul pur : `Progression`, fermeture sur les accords et recettes disponibles. Cela revient sur la note de `CLAUDE.md` qui disait « la fermeture appartient à la couche progression ». |
| S3-4 | Une **source libre n'a pas de surplus** : son extraction égale sa consommation. Cela supprime la dégénérescence signalée dans la revue de T2. |
| S3-5 | Une **analyse d'atteignabilité avant le LP** nomme les items sans source dont dépend une cible (power slugs, biomasse, déchets nucléaires…), au lieu de laisser le LP devenir infaisable sans explication. |
| S3-6 | La tolérance du figement lexicographique (D-03) vaut **ε = 1e-6 relatif** et reste configurable. |
| S3-7 | La v1 ne propose **qu'un graphe de flux**, pas de vue en arbre. Le point ouvert de D-01 est clos : l'arbre sera une question d'interface plus tard. |

## Relevé des données réelles (en-US.json, 2026-11-21)

- **Schematics de démarrage** : les `EST_Custom` sans événement qu'aucun schematic n'accorde. Il y en a 12, et seul `Schematic_StartingRecipes_C` porte des recettes automatisées : lingot, plaque et tige de fer.
- **Preset « jusqu'au palier N »** : les milestones de palier ≤ N, plus les 6 tutoriels, plus les schematics de démarrage, puis la fermeture sur les accords. Cela rend disponibles 11 recettes automatisées au palier 0, 16 au palier 2, 46 au palier 5 et 128 au palier 9.
- **Hors preset** : 163 recettes automatisées, débloquées par un disque dur (105), par la MAM (47), par un schematic Custom ou par une combinaison des deux. Elles s'ajoutent par choix explicite de schematics.
- **Sources libres** : 12, c'est-à-dire les 13 ressources brutes moins l'eau.
- **Items sans source** : power slugs, pièces de créatures, biomasse, WAT1 et WAT2, déchets nucléaires et de plutonium.

## Architecture

- **`copilot-domain`** (sans dépendance) : progression, fermeture et recettes disponibles (S3-3).
- **`copilot-gamedata`** : la **table des maxima de la carte**, sous forme de ressource versionnée. Elle contient la version du jeu, les sources et un maximum par ressource. Un chargeur `MapMaxima` la lit en `Map<ItemId, Rate>`. C'est une connaissance du jeu absente des Docs.json, mais elle reste dans l'adaptateur, pas dans le domaine.
- **`copilot-solver`** (nouveau module) : dépend de `copilot-domain` et d'**ojAlgo** (`org.ojalgo:ojalgo`). Relevé R-11 du 2026-11-21 sur Maven Central (https://central.sonatype.com/artifact/org.ojalgo/ojalgo) : dernière version **58.0.0**, publiée vers le 2026-11-11, **licence MIT**, **aucune dépendance** à l'exécution. La version exacte est figée au moment d'écrire le POM. Ce module **ne dépend pas** de `copilot-gamedata` : l'appelant lui fournit le catalogue et les maxima.

## Tranches

### T1 — Un critère, cibles fixes, surplus par défaut, vérificateur et graphe (implémentée)

**Progression (domaine)**

| # | Comportement |
|---|--------------|
| P-01 | `Progression(Set<SchematicId> unlocked)`. `GameCatalog.closure(Progression)` renvoie les schematics débloqués, fermés sur `grantedSchematics` et augmentés des schematics de démarrage. Le parcours est protégé contre les cycles et le résultat suit l'ordre du catalogue (R-03). |
| P-02 | `GameCatalog.availableRecipes(Progression)` renvoie les recettes dont au moins un schematic de `unlockedBy` appartient à la fermeture, dans l'ordre du catalogue. La recette synthétique de l'eau suit la même règle : elle devient disponible avec `Schematic_3-1_C`. |
| P-03 | `Progression.upToTier(catalog, n)` contient les milestones de palier ≤ n et les tutoriels. Les schematics d'événement (FICSMAS) n'y sont **jamais** inclus : ils doivent être ajoutés explicitement (R-04). |
| P-04 | Un schematic inconnu dans une `Progression`, ou un palier négatif, lève une `IllegalArgumentException`. |

**Table des maxima de la carte (adaptateur)**

| # | Comportement |
|---|--------------|
| M-01 | Une ressource versionnée liste le maximum de chaque source libre, avec ses hypothèses (foreuse, horloge, tapis) et ses sources. `MapMaxima.load()` la lit en `Map<ItemId, Rate>`. |
| M-02 | `RealGameDataTest` vérifie que **chaque source libre** a un maximum, sans en oublier ni en ajouter (R-07). |
| M-03 | Les valeurs sont celles de la section « Maxima de la carte ». `RealGameDataTest` en vérifie trois à titre d'exemple : fer 92 100/min, pétrole 12 600 m³/min, azote 12 000 m³/min. |

**Solveur**

| # | Comportement |
|---|--------------|
| S-01 | API : `ProductionPlanner.plan(GameCatalog, PlanRequest)` renvoie un `PlanResult`, scellé en `Plan` ou `Infeasible`. Le `PlanRequest` contient : les cibles `Map<ItemId, Rate>` (> 0), la `Progression`, les plafonds `Map<ItemId, Rate>`, les maxima de la carte (pour les poids et comme plafond par défaut d'une source libre non plafonnée) et les politiques de surplus par item. |
| S-02 | **Formulation LP** (D-01). Variables : nᵣ ≥ 0 machines par recette **disponible**, et eₛ ≥ 0 d'extraction par source libre. Pour chaque item i : Σᵣ netᵣ,ᵢ × nᵣ + eᵢ − cibleᵢ = surplusᵢ. On impose eₛ ≤ plafondₛ. Objectif : min Σ eₛ / maxₛ. Les colonnes sont construites **en filtrant `catalog.recipes()`**, jamais en itérant les ensembles `Set.copyOf` (R-03). |
| S-03 | Le coefficient net netᵣ,ᵢ (production moins consommation, par machine et par minute) est calculé par **un seul helper**, partagé par le LP et le graphe (R-09). Une recette qui consomme et produit le même item n'a donc qu'un coefficient net. |
| S-04 | **Politique de surplus** (D-04, S3-4). Par défaut : `AUTORISÉ` (surplus ≥ 0) si l'item est sinkable, `INTERDIT` (surplus = 0) sinon. Une source libre est toujours `INTERDIT`. L'appelant peut surcharger `AUTORISÉ` ou `INTERDIT` item par item. `PÉNALISÉ` arrive en T2. |
| S-05 | **Diagnostic préalable** (S3-5). Un item est atteignable s'il est une source libre ou le produit d'une recette disponible dont tous les ingrédients sont atteignables (point fixe). Si une cible n'est pas atteignable, on renvoie `Infeasible`, avec les items inatteignables et les items sans source dont ils dépendent. |
| S-06 | Un LP infeasible en T1 donne `Infeasible` avec une raison simple. Le diagnostic détaillé (λ, goulots) arrive en T3. |
| S-07 | **Plan** (D-11). Il contient : pour chaque recette, le nombre de machines exact et la proposition « ⌈n⌉ machines à x % » ; l'extraction de chaque source libre ; le surplus de chaque item, avec ses points AWESOME par minute s'il est sinkable ; les totaux (puissance moyenne via `PowerRange.average()`, nombre de machines). |
| S-08 | **Graphe de flux** (D-01, S3-7). Les nœuds sont les recettes, les sources libres, les cibles et le surplus. Les arcs portent un item et un débit net. Le graphe peut contenir des cycles. |
| S-09 | **Vérificateur indépendant** (D-16, R-01). À partir des seules recettes du catalogue, il recalcule le bilan de chaque item, puis contrôle les cibles, les plafonds, la politique de surplus, la disponibilité des recettes et la positivité des variables. Le solveur l'appelle sur **chaque** plan : un échec est un bug et lève une `IllegalStateException`. Les tests l'appellent aussi directement. |
| S-10 | **Tests de référence** (R-01), sur des chaînes calculées à la main et commentées dans le test : Plastic, dont le Heavy Oil Residue interdit en surplus impose une recette consommatrice ; la boucle Recycled Plastic ↔ Rubber ; 10 Computers en recettes standard. |
| S-11 | **Données réelles** : 10 Computers/min avec `upToTier(9)` et les maxima de la carte donnent un `Plan`, validé par le vérificateur et identique sur deux appels successifs. |

### T2 — Critères lexicographiques (D-02, D-03) (implémentée)

| # | Comportement |
|---|--------------|
| L-01 | `PlanRequest.criteria` est une liste ordonnée parmi `WEIGHTED_RESOURCES`, `POWER` (moyenne en T2, choix en T4) et `MACHINES`. Par défaut : `[WEIGHTED_RESOURCES]`. |
| L-02 | On résout un LP par niveau. L'optimum du niveau k est figé pour les niveaux suivants : objectifₖ ≤ optₖ × (1 + ε) + ε_abs. On a ε = 1e-6 par défaut, configurable (S3-6), et ε_abs est une petite constante qui couvre le cas optₖ = 0. |
| L-03 | `PÉNALISÉ` (D-04) : le surplus est autorisé, mais son total est minimisé par un critère ajouté automatiquement **en dernier niveau**. |
| L-04 | Reproductibilité : la même requête donne le même plan, y compris quand plusieurs alternatives sont à égalité (R-03). |

### T3 — Infaisabilité, mode maximiser, LP non borné (D-13, D-14, R-02) (implémentée)

| # | Comportement |
|---|--------------|
| X-01 | Quand le LP est infaisable, un second LP maximise λ ∈ [0, 1], appliqué uniformément aux cibles. `Infeasible` porte alors le plan à λ × cibles et les **goulots** : plafonds saturés et bilans stricts de surplus (D-13). |
| X-02 | Mode **maximiser** (D-14) : on maximise λ, sans borne supérieure, avec des cibles qui servent de proportions. |
| X-03 | Un LP **non borné** (R-02), par exemple une cible productible sans ressource plafonnée, donne un résultat explicite « illimité », avec les items en cause. Ce n'est jamais un plan. |

### T4 — Puissance (D-10, D-11) (implémentée)

| # | Comportement |
|---|--------------|
| W-01 | Le critère `POWER` agrège la puissance au minimum, à la moyenne ou au maximum, au choix de l'appelant. La moyenne est le défaut. |
| W-02 | Le plan donne la puissance calculée par le LP, qui est un majorant (D-11). Il donne aussi la puissance de la proposition sous-cadencée, calculée avec la loi de puissance de l'horloge du jeu (exposant ≈ 1,32). La formule exacte sera vérifiée sur le wiki avant l'implémentation de T4. |

### Notes de revue de T1 (2026-11-21)

Chasse aux cas limites et second avis Opus : aucun défaut critique ; LP, correspondance des variables, fermeture et
maxima justes sur les données réelles (balayage de 1 755 demandes, aucune exception du vérificateur). Décisions prises
à l'issue de la revue :
- **Vérificateur indépendant des coefficients** : il recalcule quantité × 60 / cycle depuis les recettes du catalogue,
  sans `NetRates` (partagé par le LP et le graphe seulement, S-03). Il contrôle aussi les recettes portées par le plan,
  les valeurs non finies, les cibles portées par le plan, et tout ce que le plan annonce (surplus, points, puissance,
  machines, arrondis, graphe). Sabotage de `NetRates` (débit par heure) : chaque plan est rejeté.
- **`LpModel`** à variables explicites (machines, extraction, surplus pour les seuls items ALLOWED), un critère par
  `Expression`, lecture par `Variable` : prépare T2 et T3, et supprime à la source le bruit de surplus (≈ 5e-8) qui
  apparaissait sur une source libre.
- **`Plan`** porte ses cibles effectives et le surplus par item avec ses points (`Surplus`, S-07).
- **Schematic de démarrage** : drapeau `Schematic.starting` posé par l'adaptateur (CUSTOM, hors événement, non accordé,
  débloque une recette automatisée), garde « au plus un » (et non « exactement un » : les fixtures n'en ont pas) ;
  `RealGameDataTest` exige exactement `Schematic_StartingRecipes_C`. L'heuristique du domaine retenait 12 schematics,
  dont 11 sans recette (boutique AWESOME, partenaires, FICSMAS non marqué).
- Un état du solveur autre qu'optimal ou INFEASIBLE est une `IllegalStateException`, pas une infaisabilité.
- Mineurs : cible < 1e-6/min refusée (elle se perdait dans la tolérance), entrées nulles refusées, arrondi tolérant au
  bruit et horloge plafonnée à 100 %, `Progression.of` tolère les doublons, `MapMaxima` refuse les jetons en trop et
  les clés vides, diagnostic qui distingue « recette non débloquée » et « cycle sans entrée ».

Limites connues : un cycle de recettes sans entrée est jugé inatteignable ; une source libre produite par une recette
sans consommateur rend le plan infaisable (S3-4 ; aucun cas réel : les 20 recettes concernées sont des conversions et
des déballages coûteux) ; les duaux pour T3 restent à traiter (points ouverts de
`CONTEXT.md`).

### Notes de T2 (2026-11-21)

Décisions prises pendant la tranche :
- **Unités** : ressources pondérées en **ppm de la carte** (Σ e / max × 10⁶), pour qu'une marge absolue fixe soit
  négligeable ; marge = 1e-6 × min(1, plus petite cible), dans l'unité du niveau (revue). ε ∈ [1e-6, 0,5] : sous 1e-6,
  le figement passait sous la tolérance du solveur et du vérificateur (1 cas sur 48 levait une IllegalStateException).
- **Poussière** : le dernier niveau dépensait la marge du figement en fractions infimes de recettes (jusqu'à 3e-7
  machine). Une première passe de nettoyage (seuil 10⁻³, validée en cours de tranche) a été jugée fautive par la revue :
  elle dégradait la requête par défaut à un seul critère (D1 : une petite recette optimale remplacée par une plus
  chère) et ne nettoyait qu'en partie. Retenu à la place :
  - après chaque niveau, une recette à 0 dont l'entrée possible dans la marge (marge / coût réduit) serait sous 10⁻³ ×
    le plus grand nombre de machines est fixée à 0 ; c'est le lexicographique exact au ε par défaut, et un ε choisi
    (1 %) garde de vrais compromis (comportement 5) ;
  - passe de nettoyage à partir de deux niveaux, seuil 10⁻⁴, niveaux précédents relâchés de 10⁻⁴, acceptée seulement si
    chaque niveau reste à 10⁻⁴ de son optimum, sinon retour au plan d'origine (3 passes au plus).
- Un niveau qui vaut déjà ≤ marge n'est pas résolu (la pénalité nulle ne déplace plus le plan).
- `PENALIZED` départage, il ne coûte pas : la pénalité est le dernier niveau (L-03).

Revue (chasse aux cas limites et second avis Opus) : cœur lexicographique juste (1 820 configurations réelles, aucune
exception au ε par défaut) ; défauts de la première passe de nettoyage corrigés comme ci-dessus. Balayage final : 240
plans × 2 ε, aucune exception ; poussière résiduelle dans 4 plans sur 240 au ε par défaut, aucune à 1 %. Les gardes
« niveau déjà optimal », « marge suivant les petites cibles » et « critère d'acceptation du nettoyage » ne sont pas
distinguées par un test : les coûts réduits couvrent déjà les cas construits (mutations survivantes).

### Notes de T3 (2026-11-21)

Interfaces validées : `PlanMode` (FIXED par défaut, MAXIMISE) ; `Plan.scale` et `Plan.bottlenecks` ; `Infeasible`
enrichie de `lambda`, `partial` et `bottlenecks` ; `Unbounded(targets, message)` dans le type scellé. Goulots par les
duaux avec tests croisés (relâcher chaque goulot fait monter λ) ; plan à λ* × (1 − 1e-6) suivant les critères de la
demande ; non borné par l'état UNBOUNDED et une garde λ > 1e9.

Découvert pendant la tranche :
- **Presolve** (sonde) : ojAlgo resserrait la borne implicite d'un plafond non saturé, qui captait le dual du vrai
  goulot. Le LP de λ est résolu dans un environnement sans presolve ; les LP lexicographiques n'ont pas changé.
- **Conditionnement** (balayage réel) : avec λ comme variable, une proportion de 10⁶ donnait λ = 0 et aucun goulot, et
  10⁵ dérivait déjà de 0,2 %. La variable du modèle est λ × la plus grande cible (coefficients dans [−1, 0[) ; le
  maximum ne dépend plus de l'échelle des proportions (test réel).
- λ × la plus petite cible sous 1e-6/min : λ = 0 et pas de plan, dans les deux modes (comme l'aperçu validé pour le mode
  maximiser) ; `Infeasible` impose λ = 0 ⇔ pas de plan partiel.

Balayage réel (182 items, palier 9 + alternatives, deux modes) : aucune exception ; chaque demande infaisable nomme au
moins un goulot ; les 91 maxima sont confirmés par le LP lexicographique, faisable à λ × (1 − 1e-4) et infaisable à
λ × (1 + 1e-4). Mutations survivantes, de défense en profondeur : signe et saturation d'un plafond (l'une des deux
gardes suffit, par les conditions d'optimalité), borne λ ≤ 1 en mode fixe (λ* < 1 dès que les cibles sont
infaisables), garde λ > 1e9 (aucun cas où ojAlgo ne rend pas UNBOUNDED). Revue (Dylan Dog) en fin de fonctionnalité,
avant la PR, selon la nouvelle règle de coût de `CLAUDE.md`.

### Notes de T4 (2026-11-21)

Formule vérifiée sur le wiki (« Tutorial:Advanced clock speed », « Clock speed », relevé du 2026-11-21) : P × (x / 100)^1,321928,
log2(2,5) arrondi, pour les bâtiments de production et les extracteurs (1,6 avant la 0.7) ; débit proportionnel à
l'horloge ; horloge de 1 % à 250 %, 4 décimales. Le wiki ne couvre pas les machines à puissance variable.

Interfaces validées : `PowerBasis` (MIN, AVERAGE par défaut, MAX) dans la demande ; `PlanPower(atFullClock, clocked)`
remplace `Plan.averagePowerMW` ; `RecipeUsage.clockedPower`. Décisions validées : même loi sur le min et le max d'une
machine variable (hypothèse non sourcée, point ouvert) ; horloge arrondie au-dessus à 4 décimales. Ajouté pendant la
tranche : plancher de 1 % (contrainte du jeu), une recette infime tourne avec un léger excédent.

Mutations : 16 sur 16 tuées après ajout de tests qui faussent chaque borne seule et isolent la plage de l'horloge. Balayage
réel : 92 plans × 3 bases, aucune exception ; la base change les recettes dans 5 plans (MIN) et 2 (MAX) ; puissance
cadencée entre 31 % et 99,7 % de celle du LP.

### Revue de fin de fonctionnalité (T3 + T4, 2026-11-21)

Dylan Dog, une passe (règle de coût), 1 500 demandes aléatoires réelles. Défauts confirmés et corrigés :
1. Vérificateur plus strict que l'arrondi de l'horloge (1e-12 contre 1e-9 de bruit absorbé) : 0,3 % des plans réels en
   IllegalStateException. Couverture tolérée à 2e-9 relatif.
2. Cibles d'ordres de grandeur très différents (8e7 et 1e-3) : λ* surestimé, plan infaisable, IllegalStateException.
   Repli par paliers (validé) ; rupture du LP de λ → Infeasible λ = 0 ; jamais une exception.
3. Garde « λ > 1e9 » : une proportion de 1e-6/min passait pour illimitée. Garde sur le débit (validé).
4. Cible minuscule satisfaite par un plan vide (tolérance absolue 1e-6) : manque toléré 1e-6 relatif + 1e-7 (validé ;
   1e-9 puis 1e-8 rejetaient du bruit réel, relevé jusqu'à 1,6e-8).
5. `roundedMachines` en `long` (validé). Trouvé en le testant : l'absorption du bruit n × (1 − 1e-9) retirait des
   machines aux très grands n (3e9 → 2 999 999 997) ; remplacée par « au plus 1e-9 au-dessus d'un entier ».

Contre-épreuve : 6 000 demandes aléatoires réelles (12 graines), une seule exception, hors T3/T4 (point ouvert de
`CONTEXT.md`). Mutations des correctifs : 4 sur 6 tuées ; survivent le repli à un seul palier (aucun cas connu où un
palier plus bas aboutit) et la garde de rupture numérique (le chemin aboutit aussi à λ = 0 sans elle).

### T5 — Poussière résiduelle (point ouvert de T2, validée le 2026-11-22)

Branche `fix/solver-dust` depuis `master` @ `307bd2b`.

Relevé (182 items × 7 ordres de critères, 644 plans, palier 9 + alternatives) : 16 plans gardent de la poussière au ε
par défaut, 3 à 1 % (l'ancien relevé, 4 sur 240, ne couvrait qu'un item sur deux). En jeu, chaque poussière devient
une machine à 1 % (plancher de l'horloge). Causes :
- **Coûts réduits nuls sous dégénérescence** : ojAlgo rend 0 pour des recettes au vrai coût d'entrée (SteelCanister :
  326 ppm par machine forcée, coût réduit lu 0, avec ou sans presolve) ; le filtre par coûts réduits ne les voit pas.
- **Nettoyage sans fin** : retirer une poussière en fait entrer une autre, et le premier niveau était relâché de 1e-4.

| # | Comportement |
|---|--------------|
| N-01 | La passe de nettoyage (au moins deux niveaux) est **restreinte au support du plan** : les recettes à 0 restent à 0, la poussière (< 10⁻⁴ × le plus grand nombre de machines) est forcée à 0, et le lexicographique complet est rejoué sur ce support. Une seule passe. |
| N-02 | Le premier niveau du plan nettoyé ne dépasse jamais sa borne figée d'origine, opt × (1 + ε) + marge. |
| N-03 | Chaque niveau suivant doit rester sous sa valeur dans le plan d'origine × (1 + 10⁻³) + marge ; sinon on garde le plan d'origine. Un critère secondaire peut donc perdre jusqu'à 0,1 % pour retirer la poussière (validé). |
| N-04 | Le filtre par coûts réduits après chaque niveau est conservé (utile hors dégénérescence). |

Prototype : 16 → 2 plans avec poussière au ε par défaut, 3 → 1 à 1 %, aucune exception, premier niveau jamais
dégradé, pire écart sur un niveau suivant +2,8e-4, temps inchangé. Résidu accepté et documenté (validé) : Space
Elevator Part 4 garde des recettes juste sous le seuil (≈ 9e-5 × la plus grande).

Écartés : un LP de test d'entrée par recette (0,4 s par demande, poussière cyclique restante) ; les seuils seuls
(16 → 9, premier niveau dégradé de 3,3e-4).

Revue (Dylan Dog, puis second avis Opus), défauts confirmés et corrigés :
1. Le rejeu refigeait chaque niveau à sa propre valeur × (1 + ε) : les niveaux suivants dépensaient cette marge et le
   plan final dépassait les limites de N-02 et N-03 (jusqu'à +0,9 % à ε = 1 %). Chaque niveau rejoué est figé au plus
   à sa limite.
2. Le rejeu résolvait aussi un niveau déjà nul (pénalité sans surplus) : son objectif identiquement nul laissait le
   niveau précédent dériver jusqu'à sa limite (+0,1 %). Même règle que la boucle principale.
3. Aucun test hors données réelles ne faisait aboutir un nettoyage : ajout d'un cas accepté et d'un cas refusé par
   N-03 (les mutants « nettoyage désactivé » et « sans N-03 » sont tués).
Notés sans correction : le rejeu infaisable quand retirer la poussière demande une recette hors support (documenté) ;
le filtre par coûts réduits, antérieur, peut exclure un vrai compromis face à une recette énorme ; un plan nettoyé
n'est pas réexaminé pour une nouvelle poussière. Contre-épreuve : 8 000 demandes aléatoires réelles, 2 exceptions,
déjà présentes sur `master` et hors nettoyage (points ouverts de `CONTEXT.md`).

### T6 — Reprise sans presolve d'un niveau en échec (point ouvert, validée le 2026-11-22)

Branche `fix/solver-presolve` depuis `master` @ `8732637`.

Cas : {QuartzCrystal 0,001/min}, palier 9, [WR, POWER, MACHINES], toutes bases : `INFEASIBLE at level MACHINES`. Les
coûts réduits ont fixé presque toutes les recettes à 0 ; il reste `Recipe_QuartzCrystal_C`, dont l'intervalle admissible
ne fait plus que 3e-10 machine. Le presolve d'ojAlgo la fixe au milieu (« badly scaled »), soit +3,3e-6 relatif, au-delà
du figement ε = 1e-6. Sans presolve, sans le filtre ou avec une marge 1 000 fois plus large, le calcul aboutit.

Pistes (16 graines × 500 demandes aléatoires réelles) : jamais de presolve règle Quartz mais casse {MotorLightweight
0,005/min} (INFEASIBLE au niveau POWER) ; cibles ramenées à 1 : 11 exceptions ; reprise avec l'autre réglage : aucune
exception hors TurboFuel (autre point ouvert), une seule reprise sur 8 000 demandes.

| # | Comportement |
|---|--------------|
| Q-01 | Si un niveau k > 0 du lexicographique ne sort pas optimal, il est résolu une seconde fois **sans presolve**, sur le même modèle (mêmes figements, mêmes recettes fixées). |
| Q-02 | Si la reprise échoue aussi : `IllegalStateException`, comme avant (un bug, jamais un résultat). |
| Q-03 | Inchangés : le premier niveau, le LP de λ (déjà sans presolve) et le rejeu du nettoyage (qui retombe sur le plan d'origine). |
| Q-04 | `LpModel` reçoit l'option « sans presolve » par l'environnement `WITHOUT_PRESOLVE` existant ; aucun état global d'ojAlgo n'est modifié. |

Résultat : 8 000 demandes aléatoires réelles, l'exception Quartz disparaît, seule reste TurboFuel (LP de λ, autre point
ouvert) ; poussière inchangée (2 et 1 sur 644). {AluminaSolution 10⁷, PackagedNitrogenGas 10⁻³} : 3 → 1 configuration
en échec sur 24.

Revue (Dylan Dog, puis second avis Opus) : aucun défaut critique ni important dans le diff ; mutations « sans reprise »
et « LP de λ avec presolve » tuées. Retenus et faits : Javadoc de `lexicographic`, ligne AluminaSolution de
`CONTEXT.md`, renommage de la fabrique d'environnement. Notés sans correction :
- **Question de spec (Q-02)** : l'échelle de λ (`scaled`) ne descend d'un palier que si le premier niveau est
  infaisable ; un niveau suivant en échec après la reprise lève une exception au lieu d'essayer le palier suivant.
  C'est le chemin de la configuration AluminaSolution restante (trace : `lexicographic` ← `scaled` ← `plan`).
- Le rejeu du nettoyage peut tomber dans le même piège et garder la poussière (repli sûr, hors périmètre, Q-03).
- Seul un état non optimal déclenche la reprise : un presolve OPTIMAL mais au-delà du figement passerait inaperçu.
- Un échec du premier niveau dû au presolve serait rapporté comme une infaisabilité, sans reprise (aucun cas connu).
- Le test unitaire dépend du comportement du presolve d'ojAlgo 58 ; pas de test sentinelle (il faudrait reproduire
  les fixations privées des coûts réduits).

### T7 — Échelle de λ et échec d'un niveau suivant (question de T6, validée le 2026-11-22)

Branche `fix/solver-scale-ladder` depuis `master` @ `9d927f7`.

Cas : {AluminaSolution 10⁷, PackagedNitrogenGas 10⁻³}, palier 9 + alternatives, [MACHINES, POWER], mode fixe, base
AVERAGE, ε = 1e-6 : `INFEASIBLE at level POWER` (`lexicographic` ← `scaled` ← `plan`). L'échelle ne descendait que sur
un premier niveau infaisable. Prototype : les paliers 1 − 1e-6 et 1 − 1e-4 échouent au niveau POWER, 1 − 1e-2 aboutit
(λ = 0,005097 contre λ* = 0,005148) ; sur 8 000 demandes aléatoires réelles, le repli ne se déclenche nulle part
ailleurs.

| # | Comportement |
|---|--------------|
| E-01 | Dans l'échelle de λ seulement (mode fixe infaisable, mode maximiser), un niveau k > 0 qui échoue encore après la reprise sans presolve fait passer au palier suivant, comme un premier niveau infaisable. |
| E-02 | Hors de l'échelle (mode fixe, premier essai à λ = 1) : `IllegalStateException`, comme avant (Q-02). |
| E-03 | Si aucun palier n'aboutit et qu'au moins un a échoué par rupture numérique (k > 0), l'`IllegalStateException` du dernier échec est levée ; si tous ont échoué au premier niveau, comportement inchangé (`Infeasible` λ = 0, goulots nommés). |
| E-04 | Le λ annoncé reste celui du plan vérifié, donc possiblement sous-estimé (ici de 1 %). |

Résultat : les 24 configurations AluminaSolution aboutissent ; 8 000 demandes aléatoires réelles inchangées (seule
reste TurboFuel, autre point ouvert).

Revue (Dylan Dog) : code juste (le rattrapage n'absorbe ni le vérificateur, ni `toPlan`, ni le nettoyage), mais E-03
n'était couvert par aucun test (mutant « λ = 0 au lieu de relancer » survivant) et E-01 seulement par un test sur
données réelles. Corrigé : la descente des paliers est extraite (`ProductionPlanner.descend`, générique) et testée en CI
sur un essai simulé (`ScaleLadderTest`) ; le mutant est tué. Notés sans correction : la frontière E-01/E-02 au premier
niveau (mutant « rupture aussi à k = 0 ») n'est pas testable sans rupture numérique construite ; une rupture au premier
niveau d'un palier sort toujours de l'échelle (hors périmètre, aucun cas connu) ; le message levé ne dit pas quel palier
a rompu.

Second avis Opus : refactorisation équivalente au code d'origine. Faits : toute la table des paliers et la « dernière »
rupture sont fixées par `ScaleLadderTest` ; Javadoc de `SCALE_STEPS`, de `lexicographic`, de `descend`, commentaire du
lancer et `CLAUDE.md` mis à jour. **Question de conception, non tranchée** : dans l'échelle, λ est de fait le premier
critère ; E-01 le cède (1 % ici, jusqu'à 90 % au palier 0,1) pour pouvoir optimiser un critère secondaire, sans signal
dans le résultat. Alternative : rendre, au même λ, le plan déjà optimal pour les niveaux 0..k−1 et évaluer les suivants
sans les résoudre (couvrirait aussi E-02).

### T8 — LP de λ non borné en mode fixe (point ouvert TurboFuel, validée le 2026-11-27)

Branche `fix/solver-scale-unbounded` depuis `master` @ `f00d8f2` (PR #6 mergée).

Cas : {LiquidTurboFuel 9 × 10⁷, SpaceElevatorPart_9 0,5}, palier 9 + alternatives, [POWER], base MAX, ε = 1 %, mode
fixe : `IllegalStateException: scale LP ended in state UNBOUNDED in fixed mode`. Reproduit sur `master` @ `f00d8f2`.
Diagnostic (2026-11-22, confirmé) : la seule différence entre les deux modes dans `LpModel.maxScale` est la borne λ ≤ 1
(`scale.upper(norm)`). La même demande en mode maximiser est OPTIMAL (λ = 1,8667e-4, goulot CAP `Desc_LiquidOil_C`) ;
avec part = 10 ou fuel ≤ 9 × 10⁶, le mode fixe est OPTIMAL. ojAlgo (sans presolve) rapporte donc à tort UNBOUNDED quand
la borne est présente. En mode fixe, on n'arrive au LP de λ que si λ = 1 est infaisable : λ* < 1 et la borne est
redondante.

| # | Comportement |
|---|--------------|
| U-01 | Mode fixe, LP de λ UNBOUNDED : le même LP est résolu une seconde fois **sans la borne λ ≤ 1**. S'il est optimal, ce second modèle remplace le premier : λ et les goulots sont lus sur lui. |
| U-02 | λ issu de la reprise est ramené à 1 au plus avant l'échelle des paliers (un λ ≥ 1 ne peut venir que du bruit, puisque λ = 1 a déjà échoué). |
| U-03 | Reprise encore UNBOUNDED, ou λ × la plus grande cible > `MAX_THROUGHPUT` : `IllegalStateException`, comme avant (un vrai bug). Reprise non optimale (autre état) : `Infeasible` λ = 0 sans goulot, comme un LP de λ en rupture numérique aujourd'hui. |
| U-04 | Mode maximiser : inchangé (UNBOUNDED → `Unbounded`), la borne n'y existe pas. |

Prototype (copie de `ProductionPlanner` dans le scratchpad, U-01 et U-02) :
- cas TurboFuel : `Infeasible(LP_INFEASIBLE)`, λ = 1,8666648e-4 avec plan partiel vérifié, goulot CAP `Desc_LiquidOil_C`,
  identiques au mode maximiser ;
- 8 000 demandes aléatoires réelles (16 graines × 500) : **0 exception** (contre 1), une seule reprise (TurboFuel) ;
- balayage poussière (644 plans × 2 ε × 2 réglages) : inchangé, 0 erreur, 2 plans poussiéreux au ε par défaut et 1 à
  ε = 1 %, comme noté dans `CONTEXT.md`.

Tests prévus (TDD) :
- CI : la décision « UNBOUNDED en mode fixe → reprise sans borne » ne peut pas être construite à la main (c'est un
  défaut numérique d'ojAlgo). Comme pour `descend` (T7), elle est extraite en une fonction testable sur des résultats
  simulés : reprise optimale → λ et goulots de la reprise, λ ramené à 1 ; reprise UNBOUNDED → exception ; reprise non
  optimale → `Infeasible` λ = 0 ; mode maximiser → pas de reprise ;
- données réelles (`RealGameSolverTest`, conditionné par `SATISFACTORY_DOCS_DIR`) : le cas TurboFuel donne `Infeasible`
  avec le λ et le goulot du mode maximiser.

Documentation : `CONTEXT.md` (point ouvert déplacé vers les points clos), `CLAUDE.md` (paragraphe « Scale λ »), Javadoc de
`scaled` et de `LpModel.maxScale`.

Résultat : cas TurboFuel → `Infeasible` au λ et au goulot du mode maximiser ; `./mvnw verify` avec données réelles,
391 tests verts ; 8 000 demandes aléatoires réelles sur le vrai code, 0 exception.

Revue (Dylan Dog) : fusionnable. `Variable.upper(null)` d'ojAlgo 58 supprime bien la borne (sources lues) ; le test réel
échoue sans la reprise. Fait : sentinelle dans le test réel (le LP borné doit rester UNBOUNDED), pour qu'une mise à jour
d'ojAlgo qui supprime le faux UNBOUNDED le signale au lieu de laisser le test passer sans rien couvrir. Notés sans
correction : le mutant « `usableScale` non appelé » survit (λ ≥ 1 après la reprise n'est pas constructible) ; le câblage
de la reprise dans `scaled` (choix du modèle repris pour les goulots) n'est couvert que par le test réel conditionné,
comme `descend` en T7.

Second avis Opus : fusionnable, déclencher sur UNBOUNDED seul est plus sûr que retirer la borne partout (un faux
INFEASIBLE du premier niveau avec presolve deviendrait un vrai UNBOUNDED sans elle). Faits : la redondance de la borne
est nuancée (premier niveau avec presolve et LP de λ sans presolve d'accord) dans la Javadoc et `CONTEXT.md`, qui
rattache le cas au point ouvert des cibles d'ordres de grandeur très différents ; test CI de la fabrique sans borne
(λ = 1 borné, λ = 2 sans borne) ; le message de l'exception dit si la garde de débit a joué et si une reprise a eu lieu.

## Vérification de fin (par tranche)

- `./mvnw verify` est vert, et `RealGameDataTest` est **exécuté**.
- Revue de code (chasse aux cas limites, puis second avis Opus), puis commit sur `feat/solver`. À la fin de T4 : PR, conformément à `CLAUDE.md`.
- `CLAUDE.md` et `CONTEXT.md` sont mis à jour avec la progression dans le domaine, le module `copilot-solver` et les points ouverts clos.

## Maxima de la carte

Ces valeurs correspondent au **maximum théorique** : tous les nœuds de la carte exploités à **250 % d'horloge**.
- **Foreuse Mk3** : 300, 600 et 1200 par minute pour un nœud impur, normal et pur. Le nœud pur atteint exactement le plafond d'un tapis Mk6, donc le tapis ne bride rien au niveau du nœud.
- **Extracteur de pétrole** : 150, 300 et 600 m³/min pour un nœud impur, normal et pur.
- **Puits** (Resource Well Extractor) : 75, 150 et 300 m³/min par nœud satellite.

Sources, relevées le 2026-11-21 :
- https://satisfactory.wiki.gg/wiki/Resource_node (nœuds et maxima) ;
- https://satisfactory.wiki.gg/wiki/Nitrogen_Gas (azote) ;
- https://satisfactory.wiki.gg/wiki/Resource_Well_Pressurizer (débits des puits).

| Ressource (`ItemId`) | Impurs | Normaux | Purs | Maximum |
|---|---|---|---|---|
| Fer (`Desc_OreIron_C`) | 39 | 42 | 46 | 92 100 /min |
| Cuivre (`Desc_OreCopper_C`) | 13 | 29 | 13 | 36 900 /min |
| Calcaire (`Desc_Stone_C`) | 15 | 50 | 29 | 69 300 /min |
| Charbon (`Desc_Coal_C`) | 15 | 31 | 16 | 42 300 /min |
| Caterium (`Desc_OreGold_C`) | 0 | 9 | 8 | 15 000 /min |
| Quartz brut (`Desc_RawQuartz_C`) | 3 | 7 | 7 | 13 500 /min |
| Soufre (`Desc_Sulfur_C`) | 6 | 5 | 5 | 10 800 /min |
| Bauxite (`Desc_OreBauxite_C`) | 5 | 6 | 6 | 12 300 /min |
| Uranium (`Desc_OreUranium_C`) | 3 | 2 | 0 | 2 100 /min |
| SAM (`Desc_SAM_C`) | 10 | 6 | 3 | 10 200 /min |
| Pétrole brut (`Desc_LiquidOil_C`) | nœuds 10 / 12 / 8, puits 8 / 6 / 4 | | | 9 900 + 2 700 = **12 600 m³/min** |
| Azote (`Desc_NitrogenGas_C`) | puits 2 / 7 / 36 | | | **12 000 m³/min** |

Réserves sur ces chiffres :
- Les débits par nœud des foreuses (300 / 600 / 1200) sont **déduits** des maxima publiés : le wiki ne les énonce pas. Ils concordent cependant avec toutes les lignes du tableau.
- Pour le pétrole des puits et l'azote, on lit les comptes comme des **nœuds satellites**. Le wiki ne le précise pas.
- La version du jeu indiquée sur ces pages n'a pas été vérifiée. La table porte la date du relevé, et `RealGameDataTest` (M-02) signalera toute source libre sans maximum.
- L'eau n'a pas de maximum : elle passe par la recette synthétique (D-09).

## Hors périmètre

- La lecture de la sauvegarde (`copilot-savegame`, D-06 et D-08), et toute interface utilisateur.
- L'optimisation de l'overclock, les power shards et les Somersloops.
- Les **débits des tapis et des tuyaux** dans le plan : on ne vérifie pas qu'un débit passe dans un tapis Mk6.
- Les dépendances et les coûts des schematics (S2-4).
- La production d'énergie : générateurs, combustibles, déchets nucléaires.
