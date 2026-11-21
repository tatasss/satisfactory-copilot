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
        String[] english = Docs.complete();
        DocsFile localized = DocsFile.parse(json(group("FGItemDescriptor",
                "{\"ClassName\":\"Desc_A_C\",\"mDisplayName\":\"Article A\"}")));

        GameCatalog catalog = DocsCatalogLoader.map(DocsFile.parse(json(english)), Optional.of(localized));

        assertThat(catalog.item(ItemId.of("Desc_A_C"))).map(Item::name).hasValue("Article A");
        assertThat(catalog.item(ItemId.of("Desc_B_C"))).map(Item::name).hasValue("Desc_B_C");
    }

    @Test
    void accepts_an_unlock_entry_without_recipes_since_not_every_unlock_kind_has_some() {
        // 272 des 672 entrées de mUnlocks réelles n'ont pas de mRecipes (déblocage d'emote, de slot d'inventaire…).
        GameCatalog catalog = load(Docs.withRequired(Docs.minimal()[0], Docs.minimal()[1], Docs.minimal()[2],
                group("FGSchematic", "{\"ClassName\":\"Schematic_A_C\",\"mType\":\"EST_Milestone\","
                        + "\"mUnlocks\":[{\"Class\":\"BP_UnlockInventorySlot_C\",\"mNumInventorySlotsUnlocked\":\"3\"}]}")));

        assertThat(catalog.recipes()).hasSize(1);
    }

    @Test
    void falls_back_to_english_when_a_localized_class_has_no_display_name() {
        DocsFile localized = DocsFile.parse(json(group("FGItemDescriptor", "{\"ClassName\":\"Desc_A_C\"}")));

        GameCatalog catalog = DocsCatalogLoader.map(DocsFile.parse(json(Docs.complete())), Optional.of(localized));

        assertThat(catalog.item(ItemId.of("Desc_A_C"))).map(Item::name).hasValue("Desc_A_C");
    }

    @Test
    void gives_zero_sink_points_to_an_item_without_the_field() {
        String withoutSinkPoints = item("Desc_A_C", "RF_SOLID").replace(",\"mResourceSinkPoints\":\"1\"", "");

        GameCatalog catalog = load(group("FGItemDescriptor", withoutSinkPoints, item("Desc_B_C", "RF_SOLID")),
                group("FGBuildableManufacturer", machine("Build_M_C")),
                group("FGRecipe", recipe("Recipe_B_C", amounts("Desc_A_C", "1"), amounts("Desc_B_C", "1"), "Build_M_C")));

        assertThat(catalog.item(ItemId.of("Desc_A_C"))).map(Item::sinkPoints).hasValue(0);
    }

    @Test
    void rejects_an_item_declared_twice_in_the_same_group() {
        assertThatThrownBy(() -> load(
                group("FGItemDescriptor", item("Desc_A_C", "RF_SOLID"), item("Desc_B_C", "RF_SOLID"), item("Desc_A_C", "RF_SOLID")),
                group("FGBuildableManufacturer", machine("Build_M_C")),
                group("FGRecipe", recipe("Recipe_B_C", amounts("Desc_A_C", "1"), amounts("Desc_B_C", "1"), "Build_M_C"))))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageContaining("Item declared twice: Desc_A_C");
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
