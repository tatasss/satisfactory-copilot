package com.satisfactorycopilot.gamedata;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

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

    @ParameterizedTest
    @ValueSource(strings = {"{}", "\"\"", "null"})
    void rejects_a_classes_value_that_is_not_an_array_and_names_the_group(String classes) {
        String json = "[{\"NativeClass\":\"/Script/FactoryGame.FGRecipe'\",\"Classes\":" + classes + "}]";

        assertThatThrownBy(() -> DocsFile.parse(json.getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageContaining("FGRecipe");
    }

    static final String VALID_GROUP = "{\"NativeClass\":\"/Script/FactoryGame.FGItemDescriptor'\",\"Classes\":[]}";

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "{\"NativeClass\":42,\"Classes\":[]}                                          | Group #1",
            "{\"NativeClass\":null,\"Classes\":[]}                                        | Group #1",
            "{\"Classes\":[]}                                                             | Group #1",
            "{\"NativeClass\":\"/Script/FactoryGame.FGRecipe'\",\"Classes\":[\"Recipe_A_C\"]} | Group FGRecipe"})
    void rejects_a_group_whose_native_class_or_classes_have_the_wrong_shape_and_locates_it(String badGroup, String location) {
        // Le groupe fautif est en 2e position (#1) : le message doit le situer (B-29b).
        String json = "[" + VALID_GROUP + "," + badGroup.strip() + "]";

        assertThatThrownBy(() -> DocsFile.parse(json.getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageStartingWith(location.strip());
    }

    @ParameterizedTest
    @ValueSource(strings = {"\n", "\r\n\r\n", "  \t"})
    void accepts_whitespace_after_the_root_array_like_the_game_files(String trailing) {
        assertThat(DocsFile.parse((JSON + trailing).getBytes(StandardCharsets.UTF_8)).classes("FGRecipe")).hasSize(2);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "[{\"NativeClass\""})
    void names_the_file_in_a_format_error_so_that_structure_and_localized_files_can_be_told_apart(String content,
            @TempDir Path dir) throws IOException {
        Path localized = dir.resolve("fr.json");
        Files.writeString(localized, content, StandardCharsets.UTF_8);

        assertThatThrownBy(() -> DocsFile.read(localized))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageStartingWith(localized + ": ")
                .hasCauseInstanceOf(GameDataFormatException.class);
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
