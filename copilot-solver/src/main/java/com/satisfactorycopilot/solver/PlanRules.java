package com.satisfactorycopilot.solver;

import com.satisfactorycopilot.domain.Item;
import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.domain.Rate;

import java.util.Set;

/**
 * Règles d'une demande, communes au LP et au vérificateur : c'est la spécification du plan, pas le solveur, donc
 * les partager ne compromet pas l'indépendance du vérificateur (D-16).
 */
final class PlanRules {

    private PlanRules() {
    }

    /** Une source libre n'a jamais de surplus (S3-4) ; sinon surcharge de l'appelant, ou défaut selon sinkable (D-04). */
    static SurplusPolicy policy(Item item, PlanRequest request, Set<ItemId> free) {
        if (free.contains(item.id())) {
            return SurplusPolicy.FORBIDDEN;
        }
        return request.surplus().getOrDefault(item.id(),
                item.sinkable() ? SurplusPolicy.ALLOWED : SurplusPolicy.FORBIDDEN);
    }

    /** Plafond d'une source libre : explicite, sinon le maximum de la carte (D-08b). */
    static Rate cap(ItemId source, PlanRequest request) {
        return request.caps().getOrDefault(source, request.mapMaxima().get(source));
    }

    static double target(ItemId item, PlanRequest request) {
        return request.targets().getOrDefault(item, Rate.ZERO).perMinute();
    }
}
