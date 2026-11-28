package com.satisfactorycopilot.application.planning;

import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.solver.Unbounded;

import java.util.stream.Collectors;

/**
 * Explication française d'un {@link Unbounded} du solveur, partagée par le 422 {@code unbounded-plan} du REST et le
 * statut {@code UNBOUNDED} du MCP (D-63, D-73).
 * <p>
 * Toute source libre a un plafond fini, celui de la carte quand aucun n'est saisi (D-08b), et un plafond saisi ne
 * dépasse pas 1e6 /min (D-75) : seul un objectif qui ne consomme aucune source libre (l'eau, l'énergie quantique)
 * peut croître sans limite. Ajouter un plafond n'y changerait rien, d'où le conseil du mode fixe.
 */
public final class UnboundedExplanation {

    private UnboundedExplanation() {
    }

    public static String of(GameCatalog catalog, Unbounded unbounded) {
        String names = unbounded.targets().stream()
                .map(id -> catalog.item(id).orElseThrow().name())
                .collect(Collectors.joining(", "));
        return "Rien ne limite la production de " + names + " : elle ne consomme aucune ressource plafonnable."
                + " Demander un débit en mode FIXED.";
    }
}
