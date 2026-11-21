package com.satisfactorycopilot.solver;

import com.satisfactorycopilot.domain.ItemId;

import java.util.List;

/**
 * Pas de plan possible. {@link Reason#UNREACHABLE} : le diagnostic préalable (S3-5) a trouvé une cible
 * inatteignable, et nomme les items sans source dont elle dépend ; le LP n'a pas été lancé.
 * {@link Reason#LP_INFEASIBLE} : le LP n'a pas de solution (plafonds, surplus interdits) ; le détail (λ, goulots)
 * arrive en T3 (D-13).
 */
public record Infeasible(Reason reason, List<ItemId> unreachableTargets, List<ItemId> missingSources, String message)
        implements PlanResult {

    public enum Reason { UNREACHABLE, LP_INFEASIBLE }

    public Infeasible {
        unreachableTargets = List.copyOf(unreachableTargets);
        missingSources = List.copyOf(missingSources);
    }
}
