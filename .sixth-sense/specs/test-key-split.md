# Spec — Fausse clé de test découpée (feat/test-key-split)

- Statut : **validée le 2026-12-01** (demande directe de l'utilisateur)
- Depuis `master` @ `d622e6a`. **Petite tâche** : un fichier de test, sans logique métier, pas de revue.

## Objectif

La clé factice de `copilot-claude/src/test/java/com/satisfactorycopilot/claude/TestRequests.java` a la forme d'une vraie clé (`sk-ant-…` suivi de plus de 20 caractères). Le hook `.githooks/pre-commit` (D-131) refuserait un commit qui touche cette ligne, et gitleaks pourrait la signaler. Elle est écrite en deux morceaux concaténés : la valeur à l'exécution ne change pas, le texte du fichier ne ressemble plus à une clé.

## Fichiers

- `TestRequests.java` : `KEY` en deux littéraux concaténés, avec un commentaire qui dit pourquoi.

## Tests

- Les tests de `copilot-claude` passent sans changement (ils comparent à `KEY`, dont la valeur est la même).
- `grep -E 'sk-ant-[A-Za-z0-9_-]{20,}'` ne trouve plus rien dans le dépôt (hors `node_modules`).
