package com.satisfactorycopilot.domain;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class SchematicTest {

    @Test
    void rejects_a_negative_tier() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new Schematic(SchematicId.of("Schematic_A_C"), "A", SchematicType.MILESTONE, -1, Set.of(), Set.of(), false, false))
                .withMessageContaining("tier");
    }

    @Test
    void a_starting_schematic_cannot_be_an_event() {
        // Le contenu FICSMAS n'est jamais acquis d'office (R-04).
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new Schematic(SchematicId.of("Schematic_A_C"), "A", SchematicType.CUSTOM, 0, Set.of(), Set.of(), true, true))
                .withMessageContaining("Schematic_A_C");
    }
}
