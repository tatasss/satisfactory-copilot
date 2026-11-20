package com.satisfactorycopilot.domain;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class RateTest {

    @Test
    void converts_a_per_cycle_quantity_into_a_per_minute_rate() {
        // Computer : 1 par cycle de 24 s -> 2.5/min
        assertThat(Rate.fromCycle(1, 24).isCloseTo(Rate.perMinute(2.5))).isTrue();
    }

    @Test
    void tolerates_floating_point_noise() {
        Rate sum = Rate.perMinute(0.1).plus(Rate.perMinute(0.2));

        assertThat(sum.perMinute()).isNotEqualTo(0.3); // le piège classique des doubles
        assertThat(sum.isCloseTo(Rate.perMinute(0.3))).isTrue();
    }

    @Test
    void tolerance_is_relative_for_large_rates() {
        assertThat(Rate.perMinute(1_000_000).isCloseTo(Rate.perMinute(1_000_000.0000001))).isTrue();
        assertThat(Rate.perMinute(1_000_000).isCloseTo(Rate.perMinute(1_000_001))).isFalse();
    }

    @Test
    void supports_arithmetic_and_negative_balances() {
        Rate balance = Rate.perMinute(10).minus(Rate.perMinute(15));

        assertThat(balance.isCloseTo(Rate.perMinute(-5))).isTrue();
        assertThat(balance.negate().times(2).isCloseTo(Rate.perMinute(10))).isTrue();
        assertThat(Rate.perMinute(5).minus(Rate.perMinute(5)).isZero()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(doubles = {0, -6})
    void rejects_non_positive_cycle_duration(double cycleSeconds) {
        assertThatIllegalArgumentException().isThrownBy(() -> Rate.fromCycle(1, cycleSeconds));
    }

    @ParameterizedTest
    @ValueSource(doubles = {Double.NaN, Double.POSITIVE_INFINITY})
    void rejects_non_finite_values(double value) {
        assertThatIllegalArgumentException().isThrownBy(() -> Rate.perMinute(value));
    }
}
