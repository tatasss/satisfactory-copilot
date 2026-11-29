# Points ouverts — questions de conception à trancher

Reportées en v2 (décision du 2026-11-22 : la v1 est un MVP), sauf mention contraire.

- **Horloge des machines à puissance variable (T4)** : le wiki ne dit pas comment l'horloge agit sur l'intervalle [min, max] du Converter, du Particle Accelerator et du Quantum Encoder. Hypothèse retenue : la loi (x / 100)^1,321928 s'applique aux deux bornes. À vérifier en jeu.
- **λ cédé pour un critère secondaire (T7)** : dans l'échelle de λ, λ est de fait le premier critère ; une rupture d'un niveau suivant fait descendre d'un palier (E-01), soit 1 % de λ perdu sur le cas connu et jusqu'à 90 % au palier 0,1, sans signal dans le résultat. Alternative : rendre, au même λ, le plan déjà optimal pour les niveaux 0..k−1 et évaluer les suivants sans les résoudre ; elle couvrirait aussi le mode fixe à λ = 1 (E-02), qui lève encore une exception.
- **Plancher de précision du figement (T6)** : ε minimal (1e-6) est de l'ordre de l'arrondi du presolve d'ojAlgo. Si d'autres ruptures apparaissent, relever ε minimal (1e-5) ou donner à la marge un plancher égal à la tolérance du solveur, plutôt qu'ajouter des reprises.
