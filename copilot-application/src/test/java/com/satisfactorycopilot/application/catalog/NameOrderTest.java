package com.satisfactorycopilot.application.catalog;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

class NameOrderTest {

    record Named(String id, String name) {
    }

    @Test
    void sorts_by_name_with_the_rules_of_the_language_then_by_id_for_a_total_order() {
        List<Named> sorted = List.of(
                        new Named("B", "Écrou"), new Named("C", "eau"), new Named("A", "Zinc"),
                        new Named("Z", "Écrou"), new Named("D", "Eau"))
                .stream()
                .sorted(NameOrder.of(Locale.FRENCH, Named::name, Named::id))
                .toList();

        // Accents et casse ne pèsent pas avant les lettres (« Écrou » entre « eau » et « Zinc ») ; ex æquo exacts
        // départagés par l'id.
        assertThat(sorted).extracting(Named::id).containsExactly("C", "D", "B", "Z", "A");
    }
}
