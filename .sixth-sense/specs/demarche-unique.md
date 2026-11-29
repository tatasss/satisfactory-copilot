# Spec — Simplifier la démarche (CLAUDE.md et CONTEXT.md)

- Statut : **validée le 2026-11-29**
- Une PR : `docs/simplify-workflow`, depuis `master`.
- Spec précédente : `.sixth-sense/specs/etape-9-mcp-server.md`

## Objectif

Une démarche unique et claire pour toute tâche, écrite à un seul endroit, et un CONTEXT.md léger.

## Constats

- « Jamais d'implémentation sans spec validée » contredisait « petite tâche : implémentation directe en TDD ».
- Revues floues : « Dylan Dog une seule fois », alors que `opus-review: true` lançait aussi une revue Opus non écrite.
- Règles seulement dans la mémoire de Claude (push bloqué par le hook, points ouverts dans CONTEXT.md) ; emplacement des specs non écrit.
- CONTEXT.md de 36 Ko : l'index réécrit les règles, et les limites acceptées s'accumulent dans « Points ouverts ».

## Changements

1. **CLAUDE.md racine** : les sections Workflow, Git et Coût deviennent une section « Démarche » numérotée, valable pour toute tâche (spec écrite toujours ; roundtable seulement pour une fonctionnalité avec des choix de conception ; revues Dylan Dog puis Opus à la fin d'une fonctionnalité, aucune pour une petite tâche ; l'utilisateur pousse, Claude ouvre la PR, ne merge jamais). Les autres sections et les CLAUDE.md des modules ne changent pas.
2. **CONTEXT.md** : glossaire inchangé ; index ramené à une ligne courte par D-xx ; « Points ouverts » remplacé par un renvoi.
3. **`docs/decisions.md`** : reçoit le texte complet de D-70 à D-93, qui n'existait que dans l'index.
4. **`docs/points-ouverts.md`** (nouveau) : « Questions de conception à trancher » et « Limites connues », par fonctionnalité.
5. **Mémoire de Claude** : retrait de ce qui est désormais dans le CLAUDE.md.
6. `model-preferences.md` inchangé (`opus-review: true`).

## Vérification

- Chaque D-01 à D-93 a une ligne dans l'index et un texte dans `docs/decisions.md`.
- Toutes les entrées de l'ancien « Points ouverts » se retrouvent dans `docs/points-ouverts.md`.
- Les liens relatifs pointent vers des fichiers existants.
- Pas de code : ni Maven, ni revue.
