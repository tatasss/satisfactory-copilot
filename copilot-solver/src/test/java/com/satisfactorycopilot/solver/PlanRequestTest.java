package com.satisfactorycopilot.solver;

import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.domain.Progression;
import com.satisfactorycopilot.domain.Rate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Map;

import static com.satisfactorycopilot.solver.Fixture.id;
import static com.satisfactorycopilot.solver.ProductionPlannerTest.maxima;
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
                .isThrownBy(() -> new PlanRequest(PLATES, Progression.of(), Map.of(), maxima("Ore", 100), nullPolicy))
                .withMessageContaining("Desc_Ingot_C");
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
}
