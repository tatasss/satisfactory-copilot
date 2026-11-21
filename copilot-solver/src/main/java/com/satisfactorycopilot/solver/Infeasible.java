package com.satisfactorycopilot.solver;

import com.satisfactorycopilot.domain.ItemId;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Pas de plan pour les cibles demandées.
 * <ul>
 *   <li>{@link Reason#UNREACHABLE} : le diagnostic préalable (S3-5) a trouvé une cible inatteignable, et nomme les
 *       items sans source dont elle dépend ; le LP n'a pas été lancé ({@code lambda} = 0, ni plan ni goulot).</li>
 *   <li>{@link Reason#LP_INFEASIBLE} : les plafonds et les surplus interdits ne permettent pas les cibles (D-13).
 *       {@code lambda} est la plus grande fraction uniforme des cibles atteignable, {@code partial} le plan à
 *       λ × cibles, et {@code bottlenecks} les contraintes qui bornent λ. Si λ × la plus petite cible passe sous
 *       {@link PlanRequest#MIN_TARGET}, rien n'est utilisable : λ = 0 et pas de plan (λ = 0 exactement quand
 *       {@code partial} est vide). En mode maximiser, seulement quand rien n'est
 *       productible.</li>
 * </ul>
 */
public record Infeasible(Reason reason, List<ItemId> unreachableTargets, List<ItemId> missingSources, String message,
                         double lambda, Optional<Plan> partial, List<Bottleneck> bottlenecks) implements PlanResult {

    public enum Reason { UNREACHABLE, LP_INFEASIBLE }

    public Infeasible {
        unreachableTargets = List.copyOf(unreachableTargets);
        missingSources = List.copyOf(missingSources);
        bottlenecks = List.copyOf(bottlenecks);
        Objects.requireNonNull(partial, "partial");
        if (!(lambda >= 0) || !Double.isFinite(lambda)) {
            throw new IllegalArgumentException("lambda must be finite and non-negative, got " + lambda);
        }
        if (partial.isPresent() != (lambda > 0) || partial.isPresent() && partial.get().scale() != lambda) {
            throw new IllegalArgumentException("partial plan " + partial.map(Plan::scale) + " inconsistent with lambda "
                    + lambda);
        }
    }

    /** Diagnostic préalable : ni λ, ni plan, ni goulot. */
    static Infeasible unreachable(List<ItemId> unreachableTargets, List<ItemId> missingSources, String message) {
        return new Infeasible(Reason.UNREACHABLE, unreachableTargets, missingSources, message, 0, Optional.empty(),
                List.of());
    }
}
