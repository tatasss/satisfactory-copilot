# Points ouverts — questions de conception à trancher

Reportées en v2 (décision du 2026-11-22 : la v1 est un MVP), sauf mention contraire.

- **λ cédé pour un critère secondaire (T7)** : dans l'échelle de λ, λ est de fait le premier critère ; une rupture d'un niveau suivant fait descendre d'un palier (E-01), soit 1 % de λ perdu sur le cas connu et jusqu'à 90 % au palier 0,1, sans signal dans le résultat. Alternative : rendre, au même λ, le plan déjà optimal pour les niveaux 0..k−1 et évaluer les suivants sans les résoudre ; elle couvrirait aussi le mode fixe à λ = 1 (E-02), qui lève encore une exception.
