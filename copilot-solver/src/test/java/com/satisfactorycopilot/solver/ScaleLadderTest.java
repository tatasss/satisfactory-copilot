package com.satisfactorycopilot.solver;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Descente des paliers de λ (T7, E-01 et E-03), sur un essai simulé : la rupture numérique ne se construit pas à la main. */
class ScaleLadderTest {

    static final ProductionPlanner.LevelBreakdown BREAKDOWN =
            new ProductionPlanner.LevelBreakdown("LP solver ended in state INFEASIBLE at level POWER");

    @Test
    void a_breakdown_moves_to_the_next_step() {
        // E-01 : les deux premiers paliers rompent, le troisième aboutit.
        List<Double> tried = new ArrayList<>();

        Optional<Map.Entry<Double, String>> found = ProductionPlanner.descend(1, 1, lambda -> {
            tried.add(lambda);
            if (tried.size() < 3) {
                throw BREAKDOWN;
            }
            return Optional.of("plan");
        });

        assertThat(tried).containsExactly(1 - 1e-6, 1 - 1e-4, 1 - 1e-2);
        assertThat(found).contains(Map.entry(1 - 1e-2, "plan"));
    }

    @Test
    void no_step_and_no_breakdown_means_nothing_is_producible() {
        // Tous les paliers ont un premier niveau infaisable : vide, le planificateur rend λ = 0 (inchangé).
        assertThat(ProductionPlanner.descend(1, 1, lambda -> Optional.empty())).isEmpty();
    }

    @Test
    void a_breakdown_is_raised_when_no_step_succeeds() {
        // E-03 : des ruptures aux paliers 1 et 3, des premiers niveaux infaisables ailleurs : la dernière rupture est
        // levée, pas λ = 0, après avoir essayé toute la table des paliers.
        ProductionPlanner.LevelBreakdown last = new ProductionPlanner.LevelBreakdown("at level MACHINES");
        List<Double> tried = new ArrayList<>();

        assertThatThrownBy(() -> ProductionPlanner.descend(1, 1, lambda -> {
            tried.add(lambda);
            if (tried.size() == 1) {
                throw BREAKDOWN;
            }
            if (tried.size() == 3) {
                throw last;
            }
            return Optional.<String>empty();
        })).isInstanceOf(ProductionPlanner.LevelBreakdown.class)
                .hasMessageContaining("at level MACHINES")
                .hasMessageContaining("last breakdown at step 0.99 × λ*")
                .hasCause(last);
        assertThat(tried).containsExactly(1 - 1e-6, 1 - 1e-4, 1 - 1e-2, 0.5, 0.1);
    }

    @Test
    void the_descent_stops_below_the_smallest_usable_target() {
        // λ × plus petite cible sous 1e-6/min : plus rien d'utilisable, les paliers suivants ne sont pas essayés.
        List<Double> tried = new ArrayList<>();

        assertThat(ProductionPlanner.descend(1, 1.5e-6, lambda -> {
            tried.add(lambda);
            return Optional.<String>empty();
        })).isEmpty();
        assertThat(tried).containsExactly(1 - 1e-6, 1 - 1e-4, 1 - 1e-2);
    }

    @Test
    void any_other_failure_escapes_the_ladder() {
        // Un plan refusé par le vérificateur ou un état inattendu au premier niveau : une IllegalStateException ordinaire,
        // jamais absorbée.
        IllegalStateException bug = new IllegalStateException("solver produced an invalid plan");

        assertThatThrownBy(() -> ProductionPlanner.descend(1, 1, lambda -> {
            throw bug;
        })).isSameAs(bug);
    }
}
