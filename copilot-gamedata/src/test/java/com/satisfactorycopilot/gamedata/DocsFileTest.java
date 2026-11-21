package com.satisfactorycopilot.gamedata;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DocsFileTest {

    static final String JSON = "[{\"NativeClass\":\"/Script/CoreUObject.Class'/Script/FactoryGame.FGRecipe'\","
            + "\"Classes\":[{\"ClassName\":\"Recipe_A_C\"},{\"ClassName\":\"Recipe_B_C\"}]}]";

    @Test
    void decodes_utf16_little_endian_with_bom_like_the_game() {
        byte[] bom = {(byte) 0xFF, (byte) 0xFE};
        byte[] body = JSON.getBytes(StandardCharsets.UTF_16LE);
        byte[] content = new byte[bom.length + body.length];
        System.arraycopy(bom, 0, content, 0, 2);
        System.arraycopy(body, 0, content, 2, body.length);

        assertThat(DocsFile.parse(content).classes("FGRecipe")).hasSize(2);
    }

    @Test
    void also_accepts_utf8_with_or_without_bom() {
        byte[] utf8 = JSON.getBytes(StandardCharsets.UTF_8);
        byte[] withBom = new byte[utf8.length + 3];
        withBom[0] = (byte) 0xEF;
        withBom[1] = (byte) 0xBB;
        withBom[2] = (byte) 0xBF;
        System.arraycopy(utf8, 0, withBom, 3, utf8.length);

        assertThat(DocsFile.parse(utf8).classes("FGRecipe")).hasSize(2);
        assertThat(DocsFile.parse(withBom).classes("FGRecipe")).hasSize(2);
    }

    @Test
    void shortens_native_class_names() {
        assertThat(DocsFile.shortNativeClass("/Script/CoreUObject.Class'/Script/FactoryGame.FGItemDescriptor'"))
                .isEqualTo("FGItemDescriptor");
    }

    @Test
    void returns_an_empty_list_for_an_unknown_native_class() {
        assertThat(DocsFile.parse(JSON.getBytes(StandardCharsets.UTF_8)).classes("FGNothing")).isEmpty();
    }

    @Test
    void rejects_a_group_whose_classes_key_is_missing_or_renamed() {
        String renamed = "[{\"NativeClass\":\"/Script/FactoryGame.FGRecipe'\",\"Klasses\":[]}]";

        assertThatThrownBy(() -> DocsFile.parse(renamed.getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageContaining("Classes");
    }

    @Test
    void rejects_trailing_content_after_the_root_array() {
        assertThatThrownBy(() -> DocsFile.parse((JSON + "garbage").getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(GameDataFormatException.class);
    }

    @Test
    void rejects_a_non_array_root() {
        assertThatThrownBy(() -> DocsFile.parse("{}".getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(GameDataFormatException.class);
    }
}
