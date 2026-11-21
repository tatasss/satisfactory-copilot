package com.satisfactorycopilot.solver;

import com.satisfactorycopilot.domain.Recipe;
import com.satisfactorycopilot.domain.RecipeId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.within;

/** Proposition jouable « ⌈n⌉ machines à x % » (D-11). */
class RecipeUsageTest {

    static final Recipe RECIPE = ProductionPlannerTest.ironChain().build().recipe(RecipeId.of("Recipe_Plate_C")).orElseThrow();

    @Test
    void rounds_up_and_underclocks() {
        RecipeUsage usage = RecipeUsage.of(RECIPE, 2.5);

        assertThat(usage.roundedMachines()).isEqualTo(3);
        assertThat(usage.clockPercent()).isCloseTo(250.0 / 3, within(1e-9));
    }

    @Test
    void tolerates_solver_noise_just_above_an_integer() {
        // Réel (revue de T1) : 8,000000000000139 machines donnaient 100,0000000000017 %.
        RecipeUsage usage = RecipeUsage.of(RECIPE, 8.000000000000139);

        assertThat(usage.roundedMachines()).isEqualTo(8);
        assertThat(usage.clockPercent()).isLessThanOrEqualTo(100);
    }

    @ParameterizedTest
    @ValueSource(doubles = {0, -1, Double.NaN, Double.POSITIVE_INFINITY})
    void rejects_a_machine_count_that_is_not_positive_and_finite(double machines) {
        assertThatIllegalArgumentException().isThrownBy(() -> RecipeUsage.of(RECIPE, machines));
    }
}
