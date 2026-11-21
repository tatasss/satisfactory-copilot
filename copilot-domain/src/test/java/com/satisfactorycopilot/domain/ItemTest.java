package com.satisfactorycopilot.domain;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class ItemTest {

    @ParameterizedTest
    @EnumSource(value = ItemForm.class, names = {"LIQUID", "GAS"})
    void rejects_a_sinkable_fluid_since_fluids_never_enter_the_sink(ItemForm fluid) {
        // L'eau a 5 points dans les données du jeu, mais aucun fluide ne passe dans l'AWESOME Sink (S2-2).
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new Item(ItemId.of("Desc_Water_C"), "Water", fluid, 5, true, true))
                .withMessageContaining("Desc_Water_C");
    }

    @Test
    void accepts_a_fluid_with_sink_points_that_is_not_sinkable() {
        assertThat(new Item(ItemId.of("Desc_Water_C"), "Water", ItemForm.LIQUID, 5, true, false).sinkable()).isFalse();
    }
}
