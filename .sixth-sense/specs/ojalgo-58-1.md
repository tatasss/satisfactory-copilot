# Spec — Montée en ojAlgo 58.1.0 (feat/ojalgo-58-1)

- Statut : **validée le 2026-12-16**, implémentée.
- Résultat du balayage (8 000 demandes, graine 58) : mêmes issues dans les trois configurations, aucune exception. Reprises sans presolve : 10 en 58.0.0, 4 en 58.1.0 (cibles minuscules, INFEASIBLE au 3ᵉ niveau), donc la reprise est gardée. `sparse` : un faux UNBOUNDED du LP de λ borné, donc non activé. Le compteur `ProductionPlanner.PRESOLVE_RETRIES` est la seam de la sentinelle T6.
- Revues : Dylan Dog (prêt avec corrections), cas réel du ciment ajouté pour garder la reprise couverte, sentinelle fusionnée dans le test du cristal de quartz, câblage T8 non couvert noté en point ouvert. Opus : le faux UNBOUNDED reste possible sur le simplexe révisé, qu'ojAlgo choisit seul pour les grands modèles (vérifié dans les sources de 58.1.0) : point ouvert gardé avec la demande qui le reproduit ; trou de couverture CI de la reprise T6 documenté ; deux régressions du presolve en 58.1.0 nommées ; `extension.md` prévient que les sentinelles dépendent des données. Non retenu : un log DEBUG de la reprise (le solveur n'a pas de journal aujourd'hui).
- Depuis `master` @ `9ba58dc`. Fonctionnalité (dépendance du solveur, tests, documentation), sans roundtable : les choix sont listés plus bas avec une recommandation.

## Objectif

ojAlgo 58.1.0 (13/12/2026, sur Maven Central) contient les deux correctifs de l'issue #58 : `234bca9` (presolve qui fixait une variable au-delà du figement, T6) et `3413173` (faux UNBOUNDED, T8). Monter la version, adapter les sentinelles et solder les points ouverts qui attendaient cette mise à jour.

## État constaté (sonde sans modifier le POM : `-Dojalgo.version=58.1.0`)

- `copilot-solver`, avec les vraies données : 147 tests, **1 échec**, la sentinelle T8 `a_fixed_scale_lp_wrongly_unbounded_is_solved_again_without_the_unit_bound` (UNBOUNDED attendu, OPTIMAL obtenu), comme annoncé.
- Changements cassants de 58.1.0 : `addSpecialOrderedSet` supprimé, objectif nommé `obj`, `NodeKey`, `ModelStrategy.markInteger` : aucun n'est utilisé par le projet (LP seulement, aucun nom d'objectif lu).

## Changements

1. `pom.xml` : `ojalgo.version` 58.0.0 → 58.1.0.
2. **Sentinelle T8** (`RealGameSolverTest`) : retirer l'assertion « le LP de λ borné sort UNBOUNDED » et son commentaire ; garder le reste du test (le mode fixe annonce le λ et le goulot du mode maximiser), qui reste une non-régression. La reprise sans la borne λ ≤ 1 est **gardée** (conseil du mainteneur).
3. **Sentinelle T6** : ajouter dans `RealGameSolverTest` un test qui résout le niveau MACHINES de {QuartzCrystal 10⁻³}, [WR, POWER, MACHINES] **avec** presolve et vérifie qu'il sort optimal (`isOptimal()`, donc OPTIMAL ou DISTINCT). Il signale toute régression du presolve d'ojAlgo. Si le niveau n'est pas atteignable proprement par `LpModel` depuis le test, constater plutôt que la reprise sans presolve ne se déclenche pas (compteur ou équivalent package-private).
4. **Balayage** (outil jetable, non commité, comme ceux de T5/T6/T8) : demandes aléatoires sur les vraies données, en comptant les reprises sans presolve (T6), les reprises sans borne (T8), les ruptures de niveau et les exceptions, en 58.0.0 puis en 58.1.0. Il décide :
   - **Reprise sans presolve (T6)** : recommandation, la **garder** même si elle ne se déclenche plus (filet bon marché, ne coûte que sur un échec) ; le point ouvert dit alors qu'elle ne sert plus sur les cas connus.
   - **`options.sparse = TRUE`** (point « Petits modèles en tableau dense ») : rejouer le balayage avec l'option ; recommandation, **ne pas l'activer** sauf si le balayage montre un échec qu'elle supprime sans en créer.
5. Documentation :
   - `copilot-solver/CLAUDE.md` : « ojAlgo (58.1.0, … ) ».
   - `docs/points-ouverts/solveur.md` : T6, T8 et tableau dense mis à jour avec les résultats du balayage ; ce qui est tranché passe dans `docs/historique.md`.
   - Le test unitaire `LexicographicTest.a_later_level_survives_the_presolve_fixing_the_last_recipe_of_a_tiny_target` reste (non-régression du plan, plus de la reprise).

## Tests

- Rouge d'abord : le POM monté fait échouer la sentinelle T8 (constaté) ; la sentinelle T6 est écrite avant d'ajuster la doc.
- `./mvnw -q verify` avec `SATISFACTORY_DOCS_DIR`, puis sans (fixtures seules).
- Revues : Dylan Dog puis Opus à la fin.
