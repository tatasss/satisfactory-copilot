package com.satisfactorycopilot.application.planning;

import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.solver.Infeasible;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Explication française d'un {@link Infeasible} du solveur, dont le message anglais n'est jamais montré (D-22).
 * Partagée par le 422 du REST et les réponses MCP, pour qu'ils disent la même chose (D-63, D-64).
 */
public final class InfeasibleExplanation {

    private InfeasibleExplanation() {
    }

    /**
     * {@link #of(GameCatalog, Infeasible)}, ou, si des recherches du MAM suffisent à débloquer la cible (D-112), une
     * cause qui le dit suivie de ces recherches, par leur nom dans l'ordre d'affichage. La cause générale (recettes
     * verrouillées, boucle sans entrée) est alors remplacée : elle orientait vers une boucle quand il manquait des
     * recherches (revue Opus).
     */
    public static String of(GameCatalog catalog, Infeasible infeasible, List<String> missingResearchNames) {
        return cause(catalog, infeasible, missingResearchNames) + researchSentence(missingResearchNames);
    }

    /**
     * {@link #of(GameCatalog, Infeasible, List)} sans la phrase qui dit de cocher les recherches : pour un adaptateur
     * qui les donne à sa façon, comme l'assistant, dont le modèle ne coche rien (D-130).
     */
    public static String cause(GameCatalog catalog, Infeasible infeasible, List<String> missingResearchNames) {
        if (missingResearchNames.isEmpty()) {
            return of(catalog, infeasible);
        }
        return "Objectif inatteignable : il manque " + (missingResearchNames.size() == 1
                ? "une recherche du MAM" : "des recherches du MAM") + " pour produire "
                + names(catalog, infeasible.unreachableTargets()) + ".";
    }

    /** « Coche la recherche du MAM « A » pour débloquer l'objectif. », au pluriel pour plusieurs ; vide sans recherche. */
    static String researchSentence(List<String> names) {
        if (names.isEmpty()) {
            return "";
        }
        List<String> quoted = names.stream().map(name -> "« " + name + " »").toList();
        if (quoted.size() == 1) {
            return " Coche la recherche du MAM " + quoted.getFirst() + " pour débloquer l'objectif.";
        }
        return " Coche les recherches du MAM " + String.join(", ", quoted.subList(0, quoted.size() - 1)) + " et "
                + quoted.getLast() + " pour débloquer l'objectif.";
    }

    public static String of(GameCatalog catalog, Infeasible infeasible) {
        if (infeasible.reason() == Infeasible.Reason.UNREACHABLE) {
            return unreachable(catalog, infeasible);
        }
        String bottlenecks = infeasible.bottlenecks().stream()
                .map(b -> switch (b.kind()) {
                    case CAP -> "l'extraction de " + name(catalog, b.item()) + " atteint son plafond";
                    case FORBIDDEN_SURPLUS -> "aucun surplus de " + name(catalog, b.item()) + " n'est permis";
                })
                .collect(Collectors.joining(" ; "));
        String limits = bottlenecks.isEmpty() ? "" : " : " + bottlenecks;
        if (infeasible.lambda() > 0) {
            // Arrondi vers le bas : le pourcentage annoncé est toujours atteignable. La marge de 1e-9 absorbe le bruit
            // du double (0,29 × 100 = 28,999999999999996 donnerait 28 %).
            long percent = (long) Math.floor(infeasible.lambda() * 100 + 1e-9);
            String share = percent < 1 ? "moins de 1 %" : percent + " %";
            return "Objectif atteignable à " + share + limits + ".";
        }
        return "Objectif inatteignable" + limits + ".";
    }

    /** Même distinction que le diagnostic du solveur : sans aucune recette, verrouillé par la progression, cycle. */
    private static String unreachable(GameCatalog catalog, Infeasible infeasible) {
        if (infeasible.missingSources().isEmpty()) {
            return "Objectif inatteignable : les recettes de " + names(catalog, infeasible.unreachableTargets())
                    + " forment une boucle qu'aucune source n'alimente.";
        }
        List<ItemId> locked = infeasible.missingSources().stream()
                .filter(id -> !catalog.recipesProducing(id).isEmpty()).toList();
        List<ItemId> sourceless = infeasible.missingSources().stream().filter(id -> !locked.contains(id)).toList();
        List<String> parts = new ArrayList<>();
        if (!sourceless.isEmpty()) {
            parts.add("aucune recette ne produit " + names(catalog, sourceless));
        }
        if (!locked.isEmpty()) {
            // Recette verrouillée par le palier ou une recherche du MAM non cochée (D-94), ou alternative non
            // cochée (D-17).
            parts.add("seules des recettes ni débloquées par le palier ou une recherche du MAM cochée,"
                    + " ni cochées parmi les alternatives produisent "
                    + names(catalog, locked));
        }
        return "Objectif inatteignable : " + String.join(" ; ", parts) + ".";
    }

    private static String name(GameCatalog catalog, ItemId id) {
        return catalog.item(id).orElseThrow().name();
    }

    private static String names(GameCatalog catalog, List<ItemId> ids) {
        return ids.stream().map(id -> name(catalog, id)).collect(Collectors.joining(", "));
    }
}
