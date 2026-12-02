# Le workflow agentique

Comment Satisfactory Copilot est construit avec Claude Code. Retour au [README](../README.md).

Le code a été écrit avec **Claude Code**, guidé par le plugin **Sixth Sense** (TDD, revue adversariale, routage des tâches vers des agents). Le développeur fixe les règles, tranche les décisions et merge ; Claude propose, implémente et fait relire son travail. Les règles de travail sont dans [CLAUDE.md](../CLAUDE.md).

## Le cycle d'une fonctionnalité

```mermaid
flowchart LR
    A[Roundtable] --> B[Décisions D-xx]
    B --> C[Spec validée]
    C --> D[TDD par tranches]
    D --> E[Revue Dylan Dog]
    E --> F[Seconde lecture Opus]
    F --> G[PR]
    G --> H[Merge par le développeur]
```

1. **Roundtable** : avant de coder, le plan est soumis à une série de questions jusqu'à une compréhension partagée. Claude s'arrête ensuite et attend le feu vert.
2. **Décisions** : chaque arbitrage reçoit un identifiant `D-xx`, résumé dans [CONTEXT.md](../CONTEXT.md) et détaillé dans [decisions/](decisions/README.md), un fichier par décision. On retrouve ces identifiants dans le code, les tests et les commits.
3. **Spec** : une spec par étape (`.sixth-sense/specs/`), découpée en tranches livrables, avec le hors-périmètre explicite. **Aucune implémentation ne commence sans spec validée.**
4. **TDD** : chaque tranche suit le cycle rouge → vert → refactor. Le test décrit un comportement (`snake_case`, par exemple `computes_ingredient_rates_at_full_clock`) et il doit échouer pour la bonne raison avant qu'on écrive le code.
5. **Revue**, une seule fois à la fin de la fonctionnalité (voir les agents ci-dessous), puis correction des points retenus.
6. **PR** sur une branche dédiée, jamais sur `master`. Sa description résume la spec, les choix faits et le résultat des revues. Le développeur seul merge.

## Les arbitrages

Une décision se prend avec ses alternatives écartées, et elle peut être révisée par une décision ultérieure qui le dit. Quelques exemples :

- **LP plutôt qu'arbre** (D-01) : une expansion récursive ne sait ni réutiliser un sous-produit d'une autre branche, ni traiter les boucles, ni basculer vers une alternative quand une ressource est plafonnée.
- **Un spike avant de s'engager** (D-38) : Foblex Flow a été testé sur sept points dans le navigateur avant d'être adopté pour la vue Graphe, avec ngx-vflow en repli si un point bloquant échouait.
- **Révision explicite** : D-57 (deux conteneurs) révise D-52 (front servi par Spring), et D-52 le signale dans l'index.
- **MVP assumé** : la v1 est un MVP. Les questions de conception ouvertes et les limites connues du solveur sont reportées en v2, mais **écrites** dans [points-ouverts.md](points-ouverts.md), pas oubliées dans une PR.

Le solveur a en plus eu son **premortem** ([premortem-solveur.md](premortem-solveur.md)) : onze manières dont il pourrait échouer (R-01 à R-11), chacune avec sa mitigation. Le vérificateur indépendant en est issu.

## Les agents

La session principale orchestre. Elle confie les tâches à des agents choisis selon leur difficulté, pour ne pas payer un gros modèle pour une tâche simple :

| Agent | Rôle |
|-------|------|
| **session principale** | dialogue avec le développeur, roundtable, spec, découpage en tâches, intégration et PR |
| `sonnet-low` / `sonnet-medium` / `sonnet-high` | implémentation en TDD, du plus simple (tâche bien bornée) au plus complexe (refactor multi-fichiers, logique non évidente) |
| `haiku-batch` | lots de petites tâches mécaniques groupées |
| `opus-high` | jugement d'architecture sans précédent dans le code, ou tâche qui a déjà échoué deux fois au niveau inférieur |
| `smart-search` | recherche web : versions de bibliothèques, wiki du jeu (loi de l'horloge, par exemple) |
| **Dylan Dog** (`dylan-dog-triage` puis `dylan-dog-hunter`) | l'enquêteur des cauchemars. Le triage classe chaque fichier du diff par niveau de risque ; le chasseur attaque les zones risquées pour trouver les cas limites, et **chaque trouvaille doit être vérifiée** (test qui échoue, sonde, lecture du code) avant d'être confirmée. Il sert aussi aux premortems. |
| `opus-review` | seconde lecture en lecture seule de la spec ou du diff, après Dylan Dog |

Les règles de coût du projet encadrent ce routage : pas de sous-agents ni de roundtable pour une petite tâche (moins de trois fichiers, sans logique métier), Dylan Dog lancé une seule fois par fonctionnalité, jamais de lecture des fichiers du jeu de 10 Mo (les tests utilisent des fixtures), Maven en mode silencieux.

Les leçons générales tirées des revues sont gardées dans `.sixth-sense/learnings.jsonl`, par exemple : un garde « catalogue non vide » global ne détecte pas qu'une seule classe du jeu a été renommée, il faut un garde par classe.

