package com.satisfactorycopilot.solver;

import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.Item;
import com.satisfactorycopilot.domain.Progression;
import com.satisfactorycopilot.domain.Rate;
import org.junit.jupiter.api.Test;
import org.ojalgo.optimisation.Optimisation;

import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import static com.satisfactorycopilot.solver.Fixture.id;
import static com.satisfactorycopilot.solver.ProductionPlannerTest.maxima;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * Reprise du LP de λ sans la borne λ ≤ 1 (T8, U-01 à U-04), sur des états simulés : le faux UNBOUNDED d'ojAlgo ne se
 * construit pas à la main.
 */
class ScaleRetryTest {

    private final AtomicInteger retries = new AtomicInteger();

    private Supplier<Optimisation.State> retry(Optimisation.State state) {
        return () -> {
            retries.incrementAndGet();
            return state;
        };
    }

    @Test
    void an_unbounded_fixed_scale_lp_is_solved_again_without_the_unit_bound() {
        // U-01 : la reprise remplace le premier modèle.
        Optimisation.State chosen = ProductionPlanner.retryWithoutUnitBound(PlanMode.FIXED, Optimisation.State.UNBOUNDED,
                s -> s, retry(Optimisation.State.OPTIMAL));

        assertThat(chosen).isEqualTo(Optimisation.State.OPTIMAL);
        assertThat(retries).hasValue(1);
    }

    @Test
    void a_retry_that_is_still_unbounded_or_not_optimal_is_returned_as_is() {
        // U-03 : le planificateur traite alors la reprise comme un premier essai (exception si UNBOUNDED, λ = 0 sinon).
        assertThat(ProductionPlanner.retryWithoutUnitBound(PlanMode.FIXED, Optimisation.State.UNBOUNDED, s -> s,
                retry(Optimisation.State.UNBOUNDED))).isEqualTo(Optimisation.State.UNBOUNDED);
        assertThat(ProductionPlanner.retryWithoutUnitBound(PlanMode.FIXED, Optimisation.State.UNBOUNDED, s -> s,
                retry(Optimisation.State.FAILED))).isEqualTo(Optimisation.State.FAILED);
        assertThat(retries).hasValue(2);
    }

    @Test
    void only_an_unbounded_fixed_scale_lp_is_solved_again() {
        // U-04 : en mode maximiser, UNBOUNDED est une vraie réponse ; en mode fixe, les autres états restent tels quels.
        assertThat(ProductionPlanner.retryWithoutUnitBound(PlanMode.MAXIMISE, Optimisation.State.UNBOUNDED, s -> s,
                retry(Optimisation.State.OPTIMAL))).isEqualTo(Optimisation.State.UNBOUNDED);
        assertThat(ProductionPlanner.retryWithoutUnitBound(PlanMode.FIXED, Optimisation.State.OPTIMAL, s -> s,
                retry(Optimisation.State.OPTIMAL))).isEqualTo(Optimisation.State.OPTIMAL);
        assertThat(ProductionPlanner.retryWithoutUnitBound(PlanMode.FIXED, Optimisation.State.INFEASIBLE, s -> s,
                retry(Optimisation.State.OPTIMAL))).isEqualTo(Optimisation.State.INFEASIBLE);
        assertThat(retries).hasValue(0);
    }

    @Test
    void the_scale_is_capped_at_one_in_fixed_mode_only() {
        // U-02 : sans la borne, du bruit pourrait donner λ ≥ 1 en mode fixe ; en mode maximiser, λ > 1 est légitime.
        assertThat(ProductionPlanner.usableScale(PlanMode.FIXED, 1.0000001)).isEqualTo(1);
        assertThat(ProductionPlanner.usableScale(PlanMode.FIXED, 0.25)).isEqualTo(0.25);
        assertThat(ProductionPlanner.usableScale(PlanMode.MAXIMISE, 3.5)).isEqualTo(3.5);
    }

    @Test
    void the_retry_model_has_no_unit_bound_in_fixed_mode() {
        // U-01 (second avis de T8) : 30 lingots/min, plafond de 60 minerais/min. Borné, le LP de λ du mode fixe s'arrête
        // à λ = 1 ; sans la borne, il atteint λ = 2. Tue le mutant « la fabrique ne retire pas la borne ».
        GameCatalog catalog = ScaleTest.smeltAndPress();
        PlanRequest request = PlanRequest.of(Map.of(id("Ingot"), Rate.perMinute(30)), Progression.of(),
                maxima("Ore", 1000)).withCap(id("Ore"), Rate.perMinute(60));
        var recipes = catalog.availableRecipes(request.progression());
        var sources = catalog.freeSources();
        var free = sources.stream().map(Item::id).collect(Collectors.toSet());

        LpModel bounded = LpModel.maxScale(catalog, request, recipes, sources, free);
        LpModel retry = LpModel.maxScaleWithoutUnitBound(catalog, request, recipes, sources, free);

        assertThat(bounded.lambda(bounded.maximiseScale())).isCloseTo(1, within(1e-9));
        assertThat(retry.lambda(retry.maximiseScale())).isCloseTo(2, within(1e-9));
    }
}
