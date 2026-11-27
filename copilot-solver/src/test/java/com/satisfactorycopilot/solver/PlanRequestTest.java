package com.satisfactorycopilot.solver;

import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.domain.Progression;
import com.satisfactorycopilot.domain.Rate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Map;

import static com.satisfactorycopilot.solver.Fixture.id;
import static com.satisfactorycopilot.solver.ProductionPlannerTest.maxima;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

/** Validation d'une demande de plan (S-01). */
class PlanRequestTest {

    static final GameCatalog CATALOG = ProductionPlannerTest.ironChain().build();
    static final Map<ItemId, Rate> PLATES = Map.of(id("Plate"), Rate.perMinute(10));

    static void plan(PlanRequest request) {
        new ProductionPlanner().plan(CATALOG, request);
    }

    // NaN et l'infini sont déjà refusés par Rate. Sous 1e-6/min, une cible se perdrait dans la tolérance du
    // vérificateur : un plan vide passerait pour la satisfaire.
    @ParameterizedTest
    @ValueSource(doubles = {0, -1, 1e-12})
    void rejects_a_target_that_is_not_positive(double rate) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> PlanRequest.of(Map.of(id("Plate"), Rate.perMinute(rate)), Progression.of(), maxima("Ore", 100)))
                .withMessageContaining("Desc_Plate_C");
    }

    @Test
    void rejects_a_negative_cap() {
        PlanRequest request = PlanRequest.of(PLATES, Progression.of(), maxima("Ore", 100));

        assertThatIllegalArgumentException().isThrownBy(() -> request.withCap(id("Ore"), Rate.perMinute(-1)))
                .withMessageContaining("Desc_Ore_C");
    }

    @Test
    void rejects_null_keys_or_values() {
        Map<ItemId, SurplusPolicy> nullPolicy = new java.util.HashMap<>();
        nullPolicy.put(id("Ingot"), null);

        assertThatIllegalArgumentException()
                .isThrownBy(() -> new PlanRequest(PLATES, Progression.of(), Map.of(), maxima("Ore", 100), nullPolicy,
                        List.of(Criterion.WEIGHTED_RESOURCES), PlanRequest.DEFAULT_FREEZE_TOLERANCE, PlanMode.FIXED,
                        PowerBasis.AVERAGE, java.util.Set.of()))
                .withMessageContaining("Desc_Ingot_C");
    }

    @Test
    void defaults_to_weighted_resources_and_a_freeze_tolerance_of_one_millionth() {
        PlanRequest request = PlanRequest.of(PLATES, Progression.of(), maxima("Ore", 100));

        assertThat(request.criteria()).containsExactly(Criterion.WEIGHTED_RESOURCES);
        assertThat(request.freezeTolerance()).isEqualTo(1e-6);
        assertThat(request.withCriteria(Criterion.POWER, Criterion.MACHINES).criteria())
                .containsExactly(Criterion.POWER, Criterion.MACHINES);
    }

    @Test
    void rejects_an_empty_or_duplicated_criteria_list() {
        PlanRequest request = PlanRequest.of(PLATES, Progression.of(), maxima("Ore", 100));

        assertThatIllegalArgumentException().isThrownBy(request::withCriteria);
        assertThatIllegalArgumentException()
                .isThrownBy(() -> request.withCriteria(Criterion.POWER, Criterion.POWER))
                .withMessageContaining("POWER");
    }

    @ParameterizedTest
    @ValueSource(doubles = {0, -1e-6, 1e-7, 0.51, Double.NaN})
    void rejects_a_freeze_tolerance_outside_its_range(double epsilon) {
        PlanRequest request = PlanRequest.of(PLATES, Progression.of(), maxima("Ore", 100));

        assertThatIllegalArgumentException().isThrownBy(() -> request.withFreezeTolerance(epsilon));
    }

    @ParameterizedTest
    @ValueSource(doubles = {1e-6, 0.01, 0.5})
    void accepts_a_freeze_tolerance_within_its_range(double epsilon) {
        // Sous 1e-6, le figement passe sous la tolérance du solveur et du vérificateur (revue de T2).
        PlanRequest request = PlanRequest.of(PLATES, Progression.of(), maxima("Ore", 100));

        assertThat(request.withFreezeTolerance(epsilon).freezeTolerance()).isEqualTo(epsilon);
    }

    @Test
    void rejects_a_penalized_surplus_on_a_free_source() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> plan(PlanRequest.of(PLATES, Progression.of(), maxima("Ore", 100))
                        .withSurplus(id("Ore"), SurplusPolicy.PENALIZED)))
                .withMessageContaining("Desc_Ore_C");
    }

    @Test
    void rejects_an_unknown_target_item() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> plan(PlanRequest.of(Map.of(id("Ghost"), Rate.perMinute(1)), Progression.of(), maxima("Ore", 100))))
                .withMessageContaining("Desc_Ghost_C");
    }

    @Test
    void rejects_a_free_source_without_map_maximum() {
        // Le poids de rareté vaut 1 / maximum : sans maximum, pas de critère.
        assertThatIllegalArgumentException()
                .isThrownBy(() -> plan(PlanRequest.of(PLATES, Progression.of(), Map.of())))
                .withMessageContaining("Desc_Ore_C");
    }

    @Test
    void rejects_a_cap_or_a_surplus_policy_on_an_item_that_does_not_fit() {
        PlanRequest request = PlanRequest.of(PLATES, Progression.of(), maxima("Ore", 100));

        // Un plafond ne s'applique qu'à une source libre : sur un autre item, il serait ignoré sans bruit.
        assertThatIllegalArgumentException()
                .isThrownBy(() -> plan(request.withCap(id("Ingot"), Rate.perMinute(5))))
                .withMessageContaining("Desc_Ingot_C");
        assertThatIllegalArgumentException()
                .isThrownBy(() -> plan(request.withSurplus(id("Ghost"), SurplusPolicy.ALLOWED)))
                .withMessageContaining("Desc_Ghost_C");
    }

    @Test
    void defaults_to_the_fixed_mode_and_can_maximise() {
        PlanRequest request = PlanRequest.of(PLATES, Progression.of(), maxima("Ore", 100));

        assertThat(request.mode()).isEqualTo(PlanMode.FIXED);
        assertThat(request.withMode(PlanMode.MAXIMISE).mode()).isEqualTo(PlanMode.MAXIMISE);
        assertThat(request.withMode(PlanMode.MAXIMISE).withCap(id("Ore"), Rate.perMinute(1)).mode())
                .isEqualTo(PlanMode.MAXIMISE);
    }

    @Test
    void defaults_to_the_average_power_and_can_choose_a_basis() {
        PlanRequest request = PlanRequest.of(PLATES, Progression.of(), maxima("Ore", 100));

        assertThat(request.powerBasis()).isEqualTo(PowerBasis.AVERAGE);
        assertThat(request.withPowerBasis(PowerBasis.MIN).withMode(PlanMode.MAXIMISE).powerBasis())
                .isEqualTo(PowerBasis.MIN);
    }
}
