# Spec — Ignorer les fichiers locaux de Claude Code (petite tâche)

- Statut : **validée le 2026-11-29**
- Une PR : `chore/gitignore-claude-local`, depuis `master`.
- Spec précédente : `.sixth-sense/specs/demarche-unique.md`

## Objectif

Que `git status` ne montre plus les fichiers locaux de Claude Code, sans rien supprimer sur le disque.

## Fichiers

- `.gitignore` : trois entrées sous un commentaire en français.
  - `.claude/launch.json` : serveurs de dev du navigateur intégré, avec des chemins absolus propres à la machine ;
  - `.claude/skills/` : skills Angular installés depuis `angular/skills`, réinstallables ;
  - `skills-lock.json` : verrou de ces skills.
- Le reste de `.claude/` n'est pas ignoré, pour pouvoir commiter plus tard un réglage partagé (`.claude/settings.json`).

## Tests

- `git status --short` ne liste plus `.claude/` ni `skills-lock.json`.
- `git check-ignore -v` confirme chacune des trois entrées.
- Les fichiers sont toujours sur le disque.
- Pas de code : ni Maven ni revue (petite tâche).
