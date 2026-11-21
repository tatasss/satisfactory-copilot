package com.satisfactorycopilot.domain;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class SchematicTest {

    @Test
    void rejects_a_negative_tier() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new Schematic(SchematicId.of("Schematic_A_C"), "A", SchematicType.MILESTONE, -1, Set.of(), Set.of(), false))
                .withMessageContaining("tier");
    }
}
