# Banc d'essai de l'assistant : Sonnet 5.5 contre Haiku 5.5 (D-132)

Fait le 2026-12-01, sur une vraie partie (paliers 1 à 5, 165 machines, sauvegarde « prise d'otage baba »), effort `medium`, stack Docker de la branche `feat/assistant-front`. Cinq questions, posées dans une même conversation à chaque modèle (la première de Sonnet dans une conversation à part). Les chiffres sont comparés au bilan de « Mon usine ».

## Questions

1. Quels sont mes 3 plus gros problèmes de production, par ordre de priorité ?
2. Combien de lingots de fer en plus me faudrait-il par minute pour faire tourner toutes mes constructrices de plaques de fer à 100 % ?
3. Propose un plan chiffré pour combler mon déficit de vis : machines, recettes et minerai nécessaires.
4. Ma production électrique suffit-elle si j'ajoute 10 constructrices et 4 assembleuses ?
5. Dans mes constructrices de vis, lesquelles sont les moins productives et où sont-elles ?

## Résultats

| | Sonnet 5.5 | Haiku 5.5 |
|---|---|---|
| Q1 | Juste : les trois déficits du bilan (plaques −30,39, vis −19,2, barres −10,39), lien avec les sorties bloquées, limites dites. | Juste dans l'ensemble ; une erreur : « chacune [des pompes] consomme 89,9 MW » (total lu comme valeur par machine). |
| Q2 | Juste : ≈ 80 lingots/min, détail par machine (`factory_machines`). | Juste : ≈ 80 lingots/min (`plan_production` et `factory_machines`), mais se contredit (60 puis 80). |
| Q3 | Juste : `plan_production` avec la recette alternative possédée « Vis en acier » (0,37 poutre → 19,2 vis/min), hypothèse « ressources de la carte » dite, piste des poutres bloquées. | Juste : même plan, minerai plafonné à la consommation mesurée et dit comme tel, surplus de lingots d'acier repéré. |
| Q4 | Juste : moyennes par machine tirées des totaux, marge ≈ 334 MW, cas pessimiste avec les valeurs du jeu signalées comme hors condensé. | **Faux** : a lu « 68 × Constructeur 142,15 MW » comme une valeur par machine, a jugé le condensé incohérent et répondu par une moyenne grossière. |
| Q5 | Juste : 5 machines les moins productives avec positions, deux zones, lien avec le déficit de barres. | Juste : mêmes machines et positions. |
| Forme | Français soigné, pourcentages, virgule décimale. | Point décimal, productivités en rapport (0,409), tutoiement. |

Sonnet a aussi « corrigé » à tort une réponse précédente (Q3) : l'historique ne garde que le texte (D-133), il n'a plus vu le résultat de l'outil qui fondait ses chiffres, les a revérifiés et les a trouvés justes. Sans conséquence, mais c'est un effet de l'historique allégé.

## Coût mesuré (tokens affichés sous chaque réponse)

| | Sortie | Écrit en cache | Lu en cache | Coût estimé |
|---|---|---|---|---|
| Sonnet 5.5, 5 questions | 6 333 | 11 972 | 48 623 | ≈ 0,10 $, soit ≈ 2 centimes par question |
| Haiku 5.5, 5 questions | 10 656 | 14 513 | 62 569 | ≈ 0,01 $, soit moins d'un dixième de centime par question |

Estimation aux tarifs du 2026-11 (Sonnet 5.5 : 2 $ / 10 $ par million, cache lu 0,10 $ ; Haiku 5.5 : 0,10 $ / 0,50 $), écriture en cache comptée à 1,25 fois l'entrée. Le cache fonctionne : à partir de la deuxième question, l'essentiel de l'entrée est lu dans le cache.

## Corrections faites après le banc

- Le condensé écrivait « Consommation par machine : 68 × Constructeur 142,15 MW », lu comme 142,15 MW par machine. Il écrit maintenant « Consommation par type de machine (total du type, pas par machine) : 68 × Constructeur : 142,15 MW » (de même pour les générateurs). Haiku, reposé sur Q4, répond alors juste (marge ≈ 334 MW).
- Le prompt demande la virgule décimale et les productivités en pourcentage : Haiku les suit après la correction.

## Conclusion

**Sonnet 5.5 reste le défaut** (D-132 inchangée) : aucune erreur sur les cinq questions, pour environ 2 centimes par question. Haiku 5.5 est utilisable pour des questions simples à un coût presque nul, mais il lit moins bien le condensé et se contredit plus souvent ; il reste au choix dans le chat. Opus n'a pas été essayé : Sonnet ne l'a pas rendu nécessaire.
