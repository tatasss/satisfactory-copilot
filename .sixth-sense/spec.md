# Spec — Découpe de la documentation (docs/split-docs)

- Statut : **validée le 2026-11-29** (choix A à F acceptés ; G remplacé : revues Dylan Dog puis Opus gardées, en plus des scripts de vérification)
- Une PR : `docs/split-docs`, depuis `master` @ merge de la PR #35.
- Spec précédente : `.sixth-sense/specs/web-graph-open-points.md`
- Documentation seule : aucun code, aucun test applicatif touché.

## Objectif

Réduire le contexte consommé à chaque session : les fichiers lus ou modifiés souvent doivent rester petits, même quand l'application grandit. Mesures de départ : `docs/decisions.md` 75 Ko (108 lignes de table, à lire en entier avant chaque `Edit`), `copilot-web/CLAUDE.md` 15 Ko, `copilot-solver/CLAUDE.md` et `copilot-gamedata/CLAUDE.md` 10 Ko chacun (chargés d'office), `docs/points-ouverts.md` 16 Ko.

## Comportement

### 1. Une décision par fichier

1. `docs/decisions/D-xx.md` pour chacune des décisions (D-01 à D-107, identifiants inchangés, donc les `D-xx` cités dans le code restent justes). Contenu : `# D-xx — <sujet de l'index>`, la section d'origine (« Vue Graphe du plan, roundtable du 2026-11-27 »), le texte complet, le statut quand la table en a un. La révision de D-04 va dans `D-04.md`, sous une rubrique « Révision ».
2. Fichiers générés une fois par un script du scratchpad (pas commité), qui vérifie que les 108 lignes sont exportées et que le texte est identique au caractère près.
3. `docs/decisions.md` est supprimé ; `docs/decisions/README.md` donne la règle de nommage et renvoie à l'index de `CONTEXT.md`.
4. Dans l'index de `CONTEXT.md`, chaque identifiant devient un lien vers son fichier.

### 2. `CLAUDE.md` des modules allégés

1. Un `CLAUDE.md` de module ne garde que ce qui vaut pour tout travail dans le module : commandes, conventions, architecture, pièges transverses.
2. Les sections propres à une fonctionnalité partent dans `docs/<module>/<sujet>.md`, avec une ligne de renvoi à leur place. Pour `copilot-web` : « MAXIMISE et plafonds » → `docs/web/maximise.md`, « Recherches du MAM » → `docs/web/mam.md`, « Vue Graphe » → `docs/web/graphe.md`. Pour `copilot-solver` et `copilot-gamedata` : les puces de détail d'une décision précise vont dans `docs/solver/*.md` et `docs/gamedata/*.md`, selon leur sujet.
3. Cible : `copilot-web/CLAUDE.md` sous 7 Ko, les deux autres sous 6 Ko. Rien n'est réécrit : les puces sont déplacées telles quelles.

### 3. Points ouverts par module

1. `docs/points-ouverts/` : `conception.md` (questions à trancher), `solveur.md`, `rest-mcp.md`, `web.md`, `docker.md`, découpés selon les sections actuelles.
2. `docs/points-ouverts.md` devient un sommaire : un lien et une ligne par fichier.
3. `docs/historique.md` ne bouge pas (rarement lu).

### 4. Démarche et liens

1. Étape 8 de la démarche du `CLAUDE.md` racine : une nouvelle décision crée `docs/decisions/D-xx.md` plus sa ligne d'index ; un point ouvert va dans le fichier de son module ; une règle propre à une fonctionnalité va dans `docs/<module>/`.
2. Tous les liens vers `docs/decisions.md` et `docs/points-ouverts.md` (CLAUDE.md, CONTEXT.md, docs/) sont mis à jour ; les specs archivées de `.sixth-sense/specs/` ne sont pas touchées.

## Choix à confirmer

- A. Un fichier par décision plutôt qu'un fichier par section de roundtable (une section fait encore jusqu'à 20 Ko).
- B. `docs/decisions.md` supprimé, sans fichier de redirection autre que le `README.md` du dossier.
- C. Sections de fonctionnalité déplacées telles quelles, sans réécriture.
- D. Cibles de taille : 7 Ko pour `copilot-web`, 6 Ko pour le solveur et gamedata.
- E. Points ouverts découpés selon les sections actuelles (5 fichiers).
- F. `historique.md` laissé tel quel.
- G. Pas de revue Dylan Dog ni Opus (aucune logique) : à la place, un script vérifie l'export des 108 décisions et que chaque lien relatif mène à un fichier existant.

## Vérification

- Le script d'export : 108 fichiers, texte identique.
- Contrôle des liens : chaque lien Markdown relatif des fichiers touchés mène à un fichier existant.
- Tailles finales mesurées et notées dans la PR.
- Pas de `./mvnw verify` ni de `npm` : aucun fichier de code ni de CI touché.
