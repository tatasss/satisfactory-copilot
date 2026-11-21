package com.satisfactorycopilot.solver;

import com.satisfactorycopilot.domain.PowerRange;
import com.satisfactorycopilot.domain.Recipe;
import com.satisfactorycopilot.domain.RecipeId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static com.satisfactorycopilot.solver.Fixture.of;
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
        // 83,3333… % arrondi au-dessus à 4 décimales (précision de l'horloge du jeu) : le débit n'est jamais manqué.
        assertThat(usage.clockPercent()).isEqualTo(83.3334);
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

    // --- T4 : horloge saisissable et puissance cadencée ---

    @Test
    void keeps_an_exact_clock_as_it_is() {
        RecipeUsage usage = RecipeUsage.of(RECIPE, 1.5);

        assertThat(usage.roundedMachines()).isEqualTo(2);
        assertThat(usage.clockPercent()).isEqualTo(75);
    }

    @Test
    void ignores_the_noise_of_the_division() {
        // 0,56 / 1 × 100 = 56,00000000000001 en double : 56 %, pas 56,0001 %.
        assertThat(RecipeUsage.of(RECIPE, 0.56).clockPercent()).isEqualTo(56);
    }

    @Test
    void never_clocks_below_one_percent() {
        // Le jeu borne l'horloge à [1 %, 250 %] : 0,001 machine se fait à 1 %, avec un léger excédent.
        RecipeUsage usage = RecipeUsage.of(RECIPE, 0.001);

        assertThat(usage.roundedMachines()).isEqualTo(1);
        assertThat(usage.clockPercent()).isEqualTo(1);
    }

    @Test
    void clocked_power_follows_the_game_power_law() {
        // Wiki : P × (horloge / 100)^1,321928 ; à 50 %, 40 % de la puissance (0,5^log2(2,5) = 1 / 2,5). 4 MW → 1,6 MW.
        RecipeUsage half = RecipeUsage.of(RECIPE, 0.5);
        RecipeUsage full = RecipeUsage.of(RECIPE, 3);

        assertThat(half.clockedPower().minMW()).isCloseTo(1.6, within(1e-5));
        assertThat(half.clockedPower().maxMW()).isEqualTo(half.clockedPower().minMW());
        assertThat(full.clockedPower()).isEqualTo(new PowerRange(12, 12));
    }

    @Test
    void clocked_power_uses_the_rounded_clock_and_every_machine() {
        // 2,5 → 3 machines à 83,3334 % : 3 × 4 MW × 0,833334^1,321928.
        RecipeUsage usage = RecipeUsage.of(RECIPE, 2.5);

        assertThat(usage.clockedPower().minMW()).isCloseTo(3 * 4 * Math.pow(0.833334, 1.321928), within(1e-9));
    }

    @Test
    void scales_both_bounds_of_a_variable_machine() {
        // Hypothèse non sourcée (validée) : la loi s'applique au minimum et au maximum. [10, 30] MW à 50 % → [4, 12].
        Recipe variable = new Fixture().raw("Ore").solid("Ingot", 2)
                .recipe("Recipe_Charge_C", 2, of("Ore", 1), of("Ingot", 1)).powerRange("Recipe_Charge_C", 10, 30)
                .build().recipe(RecipeId.of("Recipe_Charge_C")).orElseThrow();

        PowerRange clocked = RecipeUsage.of(variable, 0.5).clockedPower();

        assertThat(clocked.minMW()).isCloseTo(4, within(1e-5));
        assertThat(clocked.maxMW()).isCloseTo(12, within(1e-5));
    }

    @Test
    void counts_more_machines_than_an_int_holds() {
        // Défaut 5 : (int) Math.ceil saturait à 2³¹ − 1 au-delà (plafond manuel énorme).
        RecipeUsage usage = RecipeUsage.of(RECIPE, 3e9);

        assertThat(usage.roundedMachines()).isEqualTo(3_000_000_000L);
        assertThat(usage.clockPercent()).isEqualTo(100);
    }
}
