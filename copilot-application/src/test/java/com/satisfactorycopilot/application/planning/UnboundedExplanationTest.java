package com.satisfactorycopilot.application.planning;

import com.satisfactorycopilot.application.FixtureCatalog;
import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.solver.Unbounded;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class UnboundedExplanationTest {

    @Test
    void an_unbounded_target_consumes_no_cappable_resource_so_the_advice_is_a_fixed_rate() {
        // Toute source libre a un plafond fini (celui de la carte par défaut) : un plafond de plus ne bornerait rien.
        Unbounded unbounded = new Unbounded(List.of(ItemId.of("Desc_Water_C")), "unbounded");

        assertThat(UnboundedExplanation.of(FixtureCatalog.catalogSource().catalog(), unbounded)).isEqualTo(
                "Rien ne limite la production de Eau : elle ne consomme aucune ressource plafonnable."
                        + " Demander un débit en mode FIXED.");
    }
}
