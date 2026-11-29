# Spec — Conclure les points ouverts (docs/conclude-open-points)

- Statut : **validée le 2026-11-29**
- Depuis `master` @ `90ff982`. Spec précédente : `.sixth-sense/specs/search-nfkd.md`.
- But : vider `docs/points-ouverts/` des limites qui n'appellent plus d'action. Chaque point reçoit une des trois issues :
  - **Clore** : limite acceptée pour de bon (conforme au jeu, inatteignable, voulue ou sans effet). Il passe dans `docs/historique.md` avec sa raison en une ligne, sans changement de code.
  - **Corriger** : petit correctif, fait dans une branche dédiée (une par lot ci-dessous), chacune avec sa propre petite spec.
  - **v2** : vrai travail ou vérification en jeu ; il reste, regroupé dans une seule liste « Pistes v2 ».

## 1. À clore (historique, sans code)

Conception
- Plancher ε du figement (T6) : conditionnel (« si d'autres ruptures apparaissent ») ; aucune n'est apparue depuis T7.

Solveur
- Poussière résiduelle (T5) : 3 plans sur 644, sous 10⁻⁴ × la plus grande recette, invisibles dans le jeu.
- Nettoyage de la poussière (T5), filtre par coûts réduits (T2), cibles à 10¹⁰ d'écart : limites numériques d'un LP en double précision, sans cas réel (les cibles du jeu tiennent en 10⁶).

REST et MCP
- MAM : table écrite à la main (gardée par `RealGameMamResearchTest`), machines non liées au palier et items ramassés (conformes au jeu), recherches « Discontinued » (D-95), diagnostic combiné recherche + palier (cas rare, le message reste juste).
- Erreur grave hors de `guarded` : aucun déclencheur connu.
- stdin fermé juste après les requêtes : un vrai client MCP garde stdin ouvert.
- Refus d'un plafond sans article / langues mêlées en anglais : les messages sont français par règle du projet.
- MAXIMISE, proportions sur 15 ordres de grandeur : hors de tout usage réel.
- Plafonds partiels : conforme au jeu, dit par la description de l'outil.

Client
- Rien gardé entre deux visites : choix de produit (comme tout le formulaire).
- Échec de `GET /api/mam-research` seul : impossible avec le compose (front après back sain).
- Réinitialiser pendant le chargement du catalogue : préexistant, fenêtre de quelques ms.
- Bandeau d'instantané et lecteur d'écran : non vérifiable sans lecteur, rendu standard `role="alert"`.
- Alternative ajoutée devenue proposée : c'est la règle de D-109.
- Libellés confondus, nom seul hors du panneau Objectif : aucun nom en double dans les vraies données (D-110 préventif).
- Zone vide pendant l'attente de la police : inatteignable avec les polices embarquées (D-66).
- Parcours OpenAPI partiel : `OpenApiContractTest` voit toute dérive.
- 404 d'un nom haché sans `Cache-Control`, règle des fichiers hachés large : voulus (D-67), `public/` n'a que `favicon.ico`.
- Erreur serveur sur un plafond qui bloque la bascule, bandeau « Production illimitée » maintenu : le texte reste juste, le focus va au champ en erreur.

Conteneurisation
- `X-Forwarded-*` toujours cru, reverse proxy et `Host` : liaison à 127.0.0.1, aucune écriture ni authentification.
- amd64 seulement : aucun serveur ARM visé.
- SELinux : signalé dans `.env.example`, hors des machines visées (Windows).
- Compression en direct sur le back : le port du back sert au développement et à Swagger.
- Caches CI et images épinglées par étiquette : coût de CI seulement.
- Relais nginx (casse de `/API`, 502 de quelques secondes) et ordre de démarrage dans Docker Desktop : comportements de nginx et de Docker.
- Routes d'Angular avec un point ou un segment haché : aucune route concernée (`''` et `**`).

## 2. À corriger (petites tâches, une branche chacune)

- **A. Fichier de structure insensible à la casse** (`copilot-application`, `DocsDirectoryCatalogSource`) : chercher `en-US.json` à la casse près, comme le fichier de langue depuis D-113. Test : un dossier avec `en-us.json` se charge.
- **B. Dossier de données vide** (même classe) : un dossier qui existe mais ne contient aucun `.json` donne « Le dossier … est vide : vérifier SATISFACTORY_DOCS_DIR » au lieu de « en-US.json introuvable » (cas de Docker Desktop qui crée le dossier). Test : dossier vide.
- **C. Tas de la JVM hors de `JAVA_TOOL_OPTIONS`** (`Dockerfile`) : passer `-XX:MaxRAMPercentage=50` dans l'`ENTRYPOINT`, pour qu'un `JAVA_TOOL_OPTIONS` redéfini ne le perde plus.
- **D. Santé sans l'espace disque** (`copilot-app`, `application.properties`) : `management.health.diskspace.enabled=false`, un disque plein ne rend plus le conteneur `unhealthy` (le back n'écrit rien). Test : `/actuator/health` n'a pas de composant `diskSpace`.
- **E. Message de l'échelle de λ** (`copilot-solver`, `ProductionPlanner`) : l'exception levée quand aucun palier n'aboutit nomme le palier et le niveau qui ont rompu. Test : message.
- **F. Balayage de D-75 à 1e6** : relancer une fois le balayage des 182 items avec toutes les sources à 1e6 sur les vraies données (pas de code gardé, ou un test `RealGame…` s'il est rapide) ; clôt « marge vérifiée sur 8 cas » et le cas `UNBOUNDED` près de 1e9 non réexaminé. Si un cas rompt, il devient un point ouvert précis.
- **G. Noms des arbres du MAM en anglais** (`MamTree`) : un libellé anglais par arbre, choisi selon `COPILOT_GAME_DATA_LOCALE` ; plus de « Soufre » parmi des recettes en anglais. Test : libellés en `en-US`.

## 3. v2 (restent, en une liste)

- Horloge des machines à puissance variable (T4) : à vérifier en jeu — **à toi de la vérifier** si tu veux la clore.
- λ cédé pour un critère secondaire (T7) et mode fixe à λ = 1 (E-02) : refonte de la hiérarchie des critères.
- Reprise sans presolve (T6) : test sentinelle d'ojAlgo à la prochaine mise à jour d'ojAlgo.
- Police d'icônes de 4 Mo : sous-ensemble ou SVG.
- Images de 373 / 103 Mo : JRE jlink.
- Pistes v2 de la conteneurisation (registre, GHCR, Trivy, `info`/`metrics`, HTTPS et authentification).
- Tri d'un arbre du MAM sur la fixture : à ajouter avec la prochaine évolution de la fixture.

## Livraison

1. Cette branche (`docs/…`) : les clôtures du §1 dans `historique.md`, les fichiers de `docs/points-ouverts/` réduits au §3 et aux correctifs en attente.
2. Les lots A–G, chacun dans sa branche `feat/…` (A et B peuvent aller ensemble), en petite tâche (TDD, sans revue).
