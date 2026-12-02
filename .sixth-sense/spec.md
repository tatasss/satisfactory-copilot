# Spec — README vitrine (docs/readme-vitrine)

- Statut : **validée le 2026-12-02** (demande directe de l'utilisateur : « met à jour le README »)
- Depuis `master` @ `3437a28`. Documentation seule, sans logique métier : pas de roundtable ni de revue.

## Objectif

Un recruteur qui ouvre le dépôt doit comprendre le produit en 30 secondes. Le README commence donc par le produit, et le process de travail (roundtables, Dylan Dog, D-xx) passe dans un document à part, résumé par un paragraphe.

## Fichiers

- `README.md` : badges (CI Maven, CI Web, Docker, licence, Java 25, Angular) ; accroche produit ; court résumé en anglais ; la section « Comment ce projet est construit » réduite à un paragraphe avec un lien ; une section « Licence » ; nombre de tests mis à jour.
- `docs/workflow-agentique.md` : le contenu déplacé (cycle d'une fonctionnalité, arbitrages, agents, leçons), liens relatifs corrigés.
- `LICENSE` : MIT.

## Hors périmètre

- Description et topics GitHub : modification publique, à faire avec `gh repo edit` sur accord explicite.
- GIF de démo : enregistré ensuite avec Playwright (Edge) sur une copie de sauvegarde renommée `demo.sav`, dans `docs/images/demo.gif`.
- Sauvegarde d'exemple : l'application lit de toute façon les `Docs/*.json` du jeu, une sauvegarde seule ne permet pas de la tester sans le jeu.

## Vérification

- Tous les liens relatifs de `README.md` et de `docs/workflow-agentique.md` pointent vers des fichiers existants.
