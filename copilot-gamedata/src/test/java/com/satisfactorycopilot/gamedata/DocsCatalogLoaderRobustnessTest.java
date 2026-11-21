package com.satisfactorycopilot.gamedata;

import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.MachineId;
import com.satisfactorycopilot.domain.RecipeId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.stream.Stream;

import static com.satisfactorycopilot.gamedata.Docs.amounts;
import static com.satisfactorycopilot.gamedata.Docs.group;
import static com.satisfactorycopilot.gamedata.Docs.item;
import static com.satisfactorycopilot.gamedata.Docs.load;
import static com.satisfactorycopilot.gamedata.Docs.machine;
import static com.satisfactorycopilot.gamedata.Docs.recipe;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Un patch du jeu qui change le format doit faire échouer le chargement bruyamment,
 * jamais produire un catalogue silencieusement incomplet.
 */
class DocsCatalogLoaderRobustnessTest {

    @Test
    void the_minimal_fixture_loads() {
        assertThat(load(Docs.minimal()).recipes()).hasSize(1);
    }

    @Test
    void fails_when_no_machine_is_found_for_example_after_a_native_class_rename() {
        assertThatThrownBy(() -> load(
                group("FGItemDescriptor", item("Desc_A_C", "RF_SOLID"), item("Desc_B_C", "RF_SOLID")),
                group("FGBuildableManufacturerRenamed", machine("Build_M_C")),
                group("FGRecipe", recipe("Recipe_B_C", amounts("Desc_A_C", "1"), amounts("Desc_B_C", "1"), "Build_M_C"))))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageContaining("machine");
    }

    @Test
    void fails_when_no_automated_recipe_is_found() {
        assertThatThrownBy(() -> load(
                group("FGItemDescriptor", item("Desc_A_C", "RF_SOLID"), item("Desc_B_C", "RF_SOLID")),
                group("FGBuildableManufacturer", machine("Build_M_C")),
                group("FGRecipe", recipe("Recipe_B_C", amounts("Desc_A_C", "1"), amounts("Desc_B_C", "1"), "Build_Unknown_C"))))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageContaining("recipe");
    }

    @Test
    void rejects_an_item_declared_twice_instead_of_keeping_the_first_one() {
        // Sinon un fluide déclaré d'abord comme solide échapperait à la conversion litres → m³.
        assertThatThrownBy(() -> load(
                group("FGItemDescriptor", item("Desc_A_C", "RF_SOLID"), item("Desc_B_C", "RF_SOLID")),
                group("FGResourceDescriptor", item("Desc_A_C", "RF_LIQUID")),
                group("FGBuildableManufacturer", machine("Build_M_C")),
                group("FGRecipe", recipe("Recipe_B_C", amounts("Desc_A_C", "1000"), amounts("Desc_B_C", "1"), "Build_M_C"))))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageContaining("Desc_A_C");
    }

    @Test
    void rejects_sink_points_that_are_not_an_integer() {
        String badSinkPoints = item("Desc_A_C", "RF_SOLID").replace("\"mResourceSinkPoints\":\"1\"", "\"mResourceSinkPoints\":\"abc\"");

        assertThatThrownBy(() -> load(
                group("FGItemDescriptor", badSinkPoints, item("Desc_B_C", "RF_SOLID")),
                group("FGBuildableManufacturer", machine("Build_M_C")),
                group("FGRecipe", recipe("Recipe_B_C", amounts("Desc_A_C", "1"), amounts("Desc_B_C", "1"), "Build_M_C"))))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageContaining("Desc_A_C.mResourceSinkPoints");
    }

    static Stream<Arguments> data_rejected_by_the_domain() {
        String recipe = recipe("Recipe_B_C", amounts("Desc_A_C", "1"), amounts("Desc_B_C", "1"), "Build_M_C");
        return Stream.of(
                Arguments.of("zero amount", "Recipe_B_C", new String[]{
                        group("FGItemDescriptor", item("Desc_A_C", "RF_SOLID"), item("Desc_B_C", "RF_SOLID")),
                        group("FGBuildableManufacturer", machine("Build_M_C")),
                        group("FGRecipe", recipe("Recipe_B_C", amounts("Desc_A_C", "0"), amounts("Desc_B_C", "1"), "Build_M_C"))}),
                Arguments.of("negative sink points", "Desc_A_C", new String[]{
                        group("FGItemDescriptor", item("Desc_A_C", "RF_SOLID").replace("\"1\"}", "\"-5\"}"), item("Desc_B_C", "RF_SOLID")),
                        group("FGBuildableManufacturer", machine("Build_M_C")),
                        group("FGRecipe", recipe)}),
                Arguments.of("NaN power", "Build_M_C", new String[]{
                        group("FGItemDescriptor", item("Desc_A_C", "RF_SOLID"), item("Desc_B_C", "RF_SOLID")),
                        group("FGBuildableManufacturer", machine("Build_M_C").replace("4.000000", "NaN")),
                        group("FGRecipe", recipe)}),
                Arguments.of("duplicate recipe", "Recipe_B_C", new String[]{
                        group("FGItemDescriptor", item("Desc_A_C", "RF_SOLID"), item("Desc_B_C", "RF_SOLID")),
                        group("FGBuildableManufacturer", machine("Build_M_C")),
                        group("FGRecipe", recipe, recipe)}));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("data_rejected_by_the_domain")
    void reports_data_rejected_by_the_domain_as_a_format_error(String label, String context, String[] groups) {
        assertThatThrownBy(() -> load(groups))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageContaining(context)
                .hasCauseInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void keeps_items_in_file_order_so_that_the_solver_input_is_deterministic() {
        List<String> names = List.of("Desc_Z_C", "Desc_Y_C", "Desc_X_C", "Desc_W_C", "Desc_V_C", "Desc_U_C", "Desc_B_C", "Desc_A_C");

        GameCatalog catalog = load(
                group("FGItemDescriptor", names.stream().map(n -> item(n, "RF_SOLID")).toArray(String[]::new)),
                group("FGBuildableManufacturer", machine("Build_M_C")),
                group("FGRecipe", recipe("Recipe_B_C", amounts("Desc_A_C", "1"), amounts("Desc_B_C", "1"), "Build_M_C")));

        assertThat(catalog.items()).extracting(i -> i.id().value()).containsExactlyElementsOf(names);
    }

    @Test
    void lists_fixed_power_machines_before_variable_power_ones_whatever_the_file_order() {
        GameCatalog catalog = load(
                group("FGItemDescriptor", item("Desc_A_C", "RF_SOLID"), item("Desc_B_C", "RF_SOLID")),
                group("FGBuildableManufacturerVariablePower", machine("Build_V_C")),
                group("FGBuildableManufacturer", machine("Build_M_C")),
                group("FGRecipe", recipe("Recipe_B_C", amounts("Desc_A_C", "1"), amounts("Desc_B_C", "1"), "Build_M_C")));

        assertThat(catalog.machines()).extracting(m -> m.id().value()).containsExactly("Build_M_C", "Build_V_C");
    }

    @Test
    void tolerates_the_same_machine_listed_twice_in_produced_in() {
        GameCatalog catalog = load(
                group("FGItemDescriptor", item("Desc_A_C", "RF_SOLID"), item("Desc_B_C", "RF_SOLID")),
                group("FGBuildableManufacturer", machine("Build_M_C")),
                group("FGRecipe", recipe("Recipe_B_C", amounts("Desc_A_C", "1"), amounts("Desc_B_C", "1"),
                        "Build_M_C", "Build_M_C")));

        assertThat(catalog.recipe(RecipeId.of("Recipe_B_C")))
                .hasValueSatisfying(r -> assertThat(r.machine()).isEqualTo(MachineId.of("Build_M_C")));
    }
}
