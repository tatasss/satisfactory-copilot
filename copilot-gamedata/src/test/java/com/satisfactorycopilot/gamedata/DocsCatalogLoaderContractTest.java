package com.satisfactorycopilot.gamedata;

import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.Item;
import com.satisfactorycopilot.domain.ItemAmount;
import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.domain.MachineId;
import com.satisfactorycopilot.domain.Recipe;
import com.satisfactorycopilot.domain.RecipeId;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static com.satisfactorycopilot.gamedata.Docs.amounts;
import static com.satisfactorycopilot.gamedata.Docs.group;
import static com.satisfactorycopilot.gamedata.Docs.item;
import static com.satisfactorycopilot.gamedata.Docs.json;
import static com.satisfactorycopilot.gamedata.Docs.load;
import static com.satisfactorycopilot.gamedata.Docs.machine;
import static com.satisfactorycopilot.gamedata.Docs.recipe;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Verrouille des règles de mapping existantes que les tests sur l'extrait réel ne couvraient pas (B-14). */
class DocsCatalogLoaderContractTest {

    static final String ITEMS = group("FGItemDescriptor", item("Desc_A_C", "RF_SOLID"), item("Desc_B_C", "RF_SOLID"));

    @Test
    void keeps_recipes_produced_in_a_variable_power_machine() {
        GameCatalog catalog = load(ITEMS,
                group("FGBuildableManufacturer", machine("Build_M_C")),
                group("FGBuildableManufacturerVariablePower", machine("Build_Converter_C")),
                group("FGRecipe", recipe("Recipe_B_C", amounts("Desc_A_C", "1"), amounts("Desc_B_C", "1"), "Build_Converter_C")));

        assertThat(catalog.recipe(RecipeId.of("Recipe_B_C"))).map(Recipe::machine)
                .hasValue(MachineId.of("Build_Converter_C"));
    }

    @Test
    void rejects_a_recipe_produced_in_two_different_machines() {
        assertThatThrownBy(() -> load(ITEMS,
                group("FGBuildableManufacturer", machine("Build_M_C"), machine("Build_N_C")),
                group("FGRecipe", recipe("Recipe_B_C", amounts("Desc_A_C", "1"), amounts("Desc_B_C", "1"), "Build_M_C", "Build_N_C"))))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageContaining("several machines");
    }

    @Test
    void rejects_a_recipe_referencing_an_unknown_item() {
        assertThatThrownBy(() -> load(ITEMS,
                group("FGBuildableManufacturer", machine("Build_M_C")),
                group("FGRecipe", recipe("Recipe_B_C", amounts("Desc_Ghost_C", "1"), amounts("Desc_B_C", "1"), "Build_M_C"))))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageContaining("unknown item Desc_Ghost_C");
    }

    @Test
    void rejects_an_unknown_item_form() {
        assertThatThrownBy(() -> load(
                group("FGItemDescriptor", item("Desc_A_C", "RF_PLASMA")),
                group("FGBuildableManufacturer", machine("Build_M_C"))))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageContaining("RF_PLASMA");
    }

    @Test
    void falls_back_to_the_english_name_when_the_localized_file_lacks_it() {
        String[] english = Docs.minimal();
        DocsFile localized = DocsFile.parse(json(group("FGItemDescriptor",
                "{\"ClassName\":\"Desc_A_C\",\"mDisplayName\":\"Article A\"}")));

        GameCatalog catalog = DocsCatalogLoader.map(DocsFile.parse(json(english)), Optional.of(localized));

        assertThat(catalog.item(ItemId.of("Desc_A_C"))).map(Item::name).hasValue("Article A");
        assertThat(catalog.item(ItemId.of("Desc_B_C"))).map(Item::name).hasValue("Desc_B_C");
    }

    @Test
    void converts_gases_from_liters_to_cubic_meters_like_liquids() {
        GameCatalog catalog = load(
                group("FGItemDescriptor", item("Desc_NitrogenGas_C", "RF_GAS"), item("Desc_B_C", "RF_SOLID")),
                group("FGBuildableManufacturer", machine("Build_M_C")),
                group("FGRecipe", recipe("Recipe_B_C", amounts("Desc_NitrogenGas_C", "4000"), amounts("Desc_B_C", "1"), "Build_M_C")));

        assertThat(catalog.recipe(RecipeId.of("Recipe_B_C"))).map(Recipe::ingredients)
                .hasValue(List.of(ItemAmount.of("Desc_NitrogenGas_C", 4.0)));
    }
}
