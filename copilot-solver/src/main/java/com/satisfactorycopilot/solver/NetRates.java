package com.satisfactorycopilot.solver;

import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.domain.ItemRate;
import com.satisfactorycopilot.domain.Recipe;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Seul calcul du coefficient net d'une recette côté solveur (R-09), partagé par le LP et le graphe : débit produit
 * moins débit consommé, par machine à 100 % et par minute. Un item à la fois consommé et produit n'a donc qu'un
 * coefficient. Le vérificateur ne s'en sert pas : il refait ce calcul lui-même (D-16), pour qu'une erreur ici soit
 * détectée.
 */
final class NetRates {

    private NetRates() {
    }

    static Map<ItemId, Double> perMachine(Recipe recipe) {
        Map<ItemId, Double> net = new LinkedHashMap<>();
        for (ItemRate in : recipe.ingredientRates()) {
            net.merge(in.item(), -in.rate().perMinute(), Double::sum);
        }
        for (ItemRate out : recipe.productRates()) {
            net.merge(out.item(), out.rate().perMinute(), Double::sum);
        }
        return Collections.unmodifiableMap(net);
    }
}
