package com.satisfactorycopilot.gamedata;

import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.domain.Rate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Table des maxima de la carte (étape 3, T1b, M-01 à M-03). */
class MapMaximaTest {

    static InputStream json(String maxima) {
        return new ByteArrayInputStream(("""
                {"gameVersionDate": "2026-11-21", "sources": ["https://example.org"], "assumptions": "test",
                 "maxima": {%s}}""".formatted(maxima)).getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void loads_the_twelve_embedded_map_maxima() {
        Map<ItemId, Rate> maxima = MapMaxima.load();

        assertThat(maxima).hasSize(12);
        assertThat(maxima.get(ItemId.of("Desc_OreIron_C")).isCloseTo(Rate.perMinute(92_100))).isTrue();
        assertThat(maxima.get(ItemId.of("Desc_LiquidOil_C")).isCloseTo(Rate.perMinute(12_600))).isTrue();
        assertThat(maxima.get(ItemId.of("Desc_NitrogenGas_C")).isCloseTo(Rate.perMinute(12_000))).isTrue();
    }

    @Test
    void keeps_the_file_order() {
        Map<ItemId, Rate> maxima = MapMaxima.load(json("\"Desc_B_C\": 2, \"Desc_A_C\": 1, \"Desc_C_C\": 3"));

        assertThat(maxima.keySet()).extracting(ItemId::value).containsExactly("Desc_B_C", "Desc_A_C", "Desc_C_C");
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-5", "\"92100\"", "null", "true", "{}"})
    void rejects_a_maximum_that_is_not_a_positive_number(String value) {
        assertThatThrownBy(() -> MapMaxima.load(json("\"Desc_A_C\": 1, \"Desc_Bad_C\": " + value)))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageContaining("Desc_Bad_C");
    }

    @Test
    void rejects_a_duplicate_item() {
        assertThatThrownBy(() -> MapMaxima.load(json("\"Desc_A_C\": 1, \"Desc_A_C\": 2")))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageContaining("Desc_A_C");
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"maxima\": [1, 2]}", "{}", "[", "{\"maxima\": {}}",
            "{\"maxima\": {\"Desc_A_C\": 1}} {}", "{\"maxima\": {\" \": 1}}"})
    void rejects_a_malformed_or_empty_table(String content) {
        assertThatThrownBy(() -> MapMaxima.load(new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8))))
                .isInstanceOf(GameDataFormatException.class);
    }
}
