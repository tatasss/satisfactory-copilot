# Points ouverts — Solveur (`copilot-solver`)

Risques résiduels sans correction, reportés en v2.

- **Reprise sans presolve (T6)** : seul un état non optimal la déclenche ; un résultat « optimal » mais au-delà du figement passerait inaperçu (le vérificateur ne contrôle pas les figements). Un échec du premier niveau dû au presolve serait rapporté comme une infaisabilité, sans reprise. Le test unitaire dépend du presolve d'ojAlgo 58 : aucun test sentinelle ne signale une reprise devenue inutile après une mise à jour ; à ajouter avec la prochaine mise à jour d'ojAlgo.
- **Échelle de λ (T7)** : une rupture au premier niveau d'un palier sort toujours de l'échelle ; le message levé ne dit pas quel palier a rompu (correction prévue, lot E de `docs/conclude-open-points`) ; le mutant « rupture aussi au premier niveau » n'est pas testable sans rupture numérique construite.
