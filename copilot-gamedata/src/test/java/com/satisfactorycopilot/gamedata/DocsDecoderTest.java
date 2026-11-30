package com.satisfactorycopilot.gamedata;

import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.RecipeId;
import com.satisfactorycopilot.domain.SchematicType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.satisfactorycopilot.gamedata.Docs.group;
import static com.satisfactorycopilot.gamedata.Docs.json;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Décodage vers les records (étape 2, T1) : localisation des erreurs (E-03) et mapping sans substituts (E-04). */
class DocsDecoderTest {

    @Test
    void locates_a_decoding_error_in_the_structure_file(@TempDir Path dir) throws IOException {
        String[] groups = Docs.complete();
        groups[2] = groups[2].replace("\"mDisplayName\":\"Recipe_B_C\"", "\"mDisplayName\":[]");
        Path structure = Files.write(dir.resolve("en-US.json"), json(groups));

        assertThatThrownBy(() -> DocsCatalogLoader.load(structure))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageStartingWith(structure + ": FGRecipe[0] Recipe_B_C.mDisplayName is not a string but ARRAY");
    }

    @Test
    void locates_a_decoding_error_in_the_localized_file(@TempDir Path dir) throws IOException {
        // Limite connue de l'étape 1 : une erreur du fichier localisé ne disait pas de quel fichier elle venait.
        Path structure = Files.write(dir.resolve("en-US.json"), json(Docs.complete()));
        Path localized = Files.write(dir.resolve("fr.json"),
                json(group("FGItemDescriptor", "{\"ClassName\":\"Desc_A_C\",\"mDisplayName\":{}}")));

        assertThatThrownBy(() -> DocsCatalogLoader.load(structure, localized))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageStartingWith(localized + ": FGItemDescriptor[0] Desc_A_C.mDisplayName is not a string but OBJECT");
    }

    @Test
    void reads_a_localized_class_name_only_when_the_class_has_a_display_name() {
        // Comportement d'avant T1 (E-02) : ClassName n'est lu que si un nom non vide est fourni.
        DocsFile localized = DocsFile.parse(json(group("FGItemDescriptor",
                "{\"ClassName\":12,\"mDisplayName\":\"\"}", "{\"ClassName\":[]}", "{\"ClassName\":\"Desc_A_C\",\"mDisplayName\":\"Article A\"}")));

        assertThat(DocsDecoder.localizedNames(localized)).containsExactly(Map.entry("Desc_A_C", "Article A"));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
            "mIngredients | FGRecipe[0] Recipe_B_C.mIngredients",
            "mProduct     | FGRecipe[0] Recipe_B_C.mProduct",
            "mRecipes     | FGSchematic[0] Schematic_Alt_C.mUnlocks[0].mRecipes"})
    void locates_an_error_in_an_unreal_string_like_any_other_decoding_error(String field, String location) {
        // Le mini-format Unreal est de la forme (S2-1) : son erreur doit être située comme les autres (E-03).
        String[] groups = Docs.withRequired(Docs.minimal()[0], Docs.minimal()[1], Docs.minimal()[2],
                DocsCatalogLoaderRobustnessTest.ALTERNATE_SCHEMATIC);
        String[] broken = Arrays.stream(groups)
                .map(g -> g.replaceFirst("\"" + field + "\":\"(?:[^\"\\\\]|\\\\.)*\"", "\"" + field + "\":\"None\""))
                .toArray(String[]::new);

        assertThatThrownBy(() -> Docs.loadExactly(broken))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageStartingWith(DocsFile.IN_MEMORY + ": " + location + ": ");
    }

    @Test
    void names_an_in_memory_source_without_failing() {
        String[] groups = Docs.complete();
        groups[0] = groups[0].replace("{\"ClassName\":\"Desc_B_C\",", "{");

        assertThatThrownBy(() -> Docs.loadExactly(groups))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageStartingWith(DocsFile.IN_MEMORY + ": FGItemDescriptor[1] <class without ClassName>.ClassName is missing");
    }

    @Test
    void maps_hand_built_records_without_any_required_native_class_placeholder() {
        // E-04 : pas de schematic, pas de ressource, pas de machine variable : le mapping ne valide plus la forme.
        DecodedDocs decoded = new DecodedDocs(
                List.of(new DocsItem("Desc_A_C", "A", "RF_SOLID", null), new DocsItem("Desc_B_C", "B", "RF_SOLID", "2")),
                Set.of(),
                List.of(new DocsMachine("Build_M_C", "M", "4.000000")),
                List.of(),
                List.of(new DecodedDocs.DecodedRecipe("Recipe_B_C", "B", List.of(new RawItemAmount("Desc_A_C", 1)),
                        List.of(new RawItemAmount("Desc_B_C", 1)), List.of("Build_M_C"), "2.000000", null, null)),
                List.of(new DecodedDocs.DecodedSchematic("Schematic_A_C", "A", SchematicType.MILESTONE, 1, "",
                        List.of("Recipe_B_C"), List.of())), List.of(), List.of(), Map.of());

        GameCatalog catalog = DocsCatalogLoader.map(decoded, Map.of());

        assertThat(catalog.recipe(RecipeId.of("Recipe_B_C"))).isPresent();
    }

    @Test
    void names_the_recipe_when_a_hand_built_variable_power_field_is_missing() {
        // Le décodeur exige ces champs ; un DecodedDocs construit à la main ne doit pas donner une NPE anonyme.
        DecodedDocs decoded = new DecodedDocs(
                List.of(new DocsItem("Desc_A_C", "A", "RF_SOLID", "1"), new DocsItem("Desc_B_C", "B", "RF_SOLID", "2")),
                Set.of(), List.of(), List.of(new DocsMachine("Build_Converter_C", "Converter", "0.000000")),
                List.of(new DecodedDocs.DecodedRecipe("Recipe_B_C", "B", List.of(new RawItemAmount("Desc_A_C", 1)),
                        List.of(new RawItemAmount("Desc_B_C", 1)), List.of("Build_Converter_C"), "2.000000", null, "300.000000")),
                List.of(new DecodedDocs.DecodedSchematic("Schematic_A_C", "A", SchematicType.MILESTONE, 1, "",
                        List.of("Recipe_B_C"), List.of())), List.of(), List.of(), Map.of());

        assertThatThrownBy(() -> DocsCatalogLoader.map(decoded, Map.of()))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageContaining("Recipe_B_C.mVariablePowerConsumptionConstant");
    }

    @Test
    void the_decoder_checks_required_native_classes_before_anything_else() {
        String[] withoutSchematics = Arrays.stream(Docs.complete())
                .filter(g -> !g.contains("FactoryGame.FGSchematic'"))
                .toArray(String[]::new);

        assertThatThrownBy(() -> DocsDecoder.decode(DocsFile.parse(json(withoutSchematics))))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageContaining("Required native class FGSchematic");
    }
}
