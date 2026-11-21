package com.satisfactorycopilot.domain;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class PowerRangeTest {

    @Test
    void averages_the_minimum_and_maximum_like_the_game() {
        // Moyenne en jeu d'une machine à puissance variable : constant + factor / 2 (D-10).
        assertThat(new PowerRange(100, 400).average()).isEqualTo(250);
    }

    @Test
    void accepts_a_fixed_power_as_a_degenerate_range() {
        assertThat(new PowerRange(4, 4).average()).isEqualTo(4);
    }

    @Test
    void treats_negative_zero_as_zero() {
        // "-0.000000" se parse en -0.0 : sans normalisation, [-0, 5] ne serait pas égal à [0, 5].
        assertThat(new PowerRange(-0.0, 5)).isEqualTo(new PowerRange(0, 5));
    }

    @ParameterizedTest
    @CsvSource({"400, 100", "-1, 10", "NaN, 10", "10, Infinity"})
    void rejects_an_inverted_negative_or_non_finite_range(double min, double max) {
        assertThatIllegalArgumentException().isThrownBy(() -> new PowerRange(min, max));
    }
}
