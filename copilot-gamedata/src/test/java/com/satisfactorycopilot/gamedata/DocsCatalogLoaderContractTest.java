package com.satisfactorycopilot.gamedata;

import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.Item;
import com.satisfactorycopilot.domain.ItemAmount;
import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.domain.Machine;
import com.satisfactorycopilot.domain.MachineId;
import com.satisfactorycopilot.domain.PowerRange;
import com.satisfactorycopilot.domain.Rate;
import com.satisfactorycopilot.domain.Recipe;
import com.satisfactorycopilot.domain.RecipeId;
import com.satisfactorycopilot.domain.Schematic;
import com.satisfactorycopilot.domain.SchematicId;
import com.satisfactorycopilot.domain.SchematicType;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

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
                group("FGBuildableManufacturerVariablePower", variableMachine("Build_Converter_C")),
                // E-16 : une recette de machine variable porte ses champs de puissance variable.
                group("FGRecipe", withVariablePower(recipe("Recipe_B_C", amounts("Desc_A_C", "1"), amounts("Desc_B_C", "1"),
                        "Build_Converter_C"), "100.000000", "300.000000")));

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
                group("FGSchematic", Docs.schematic("Schematic_A_C", "EST_Milestone",
                        "{\"Class\":\"BP_UnlockInventorySlot_C\",\"mNumInventorySlotsUnlocked\":\"3\"}",
                        Docs.recipeUnlock("Recipe_B_C")))));

        assertThat(catalog.recipes()).filteredOn(r -> !r.synthetic()).hasSize(1);
    }

    @Test
    void falls_back_to_english_when_a_localized_class_has_no_display_name() {
        DocsFile localized = DocsFile.parse(json(group("FGItemDescriptor", "{\"ClassName\":\"Desc_A_C\"}")));

        GameCatalog catalog = DocsCatalogLoader.map(DocsFile.parse(json(Docs.complete())), Optional.of(localized));

        assertThat(catalog.item(ItemId.of("Desc_A_C"))).map(Item::name).hasValue("Desc_A_C");
    }

    // --- Étape 2, T2 : ressources brutes et sinkable ---

    @Test
    void marks_resource_descriptors_and_only_them_as_raw_resources() {
        GameCatalog catalog = load(ITEMS, group("FGResourceDescriptor", item("Desc_OreIron_C", "RF_SOLID")),
                group("FGBuildableManufacturer", machine("Build_M_C")),
                group("FGRecipe", recipe("Recipe_B_C", amounts("Desc_A_C", "1"), amounts("Desc_B_C", "1"), "Build_M_C")));

        // Desc_Water_C : ajouté par Docs avec l'extracteur d'eau (requis depuis T5), c'est bien une ressource brute.
        assertThat(catalog.rawResources()).extracting(i -> i.id().value()).containsExactly("Desc_OreIron_C", "Desc_Water_C");
        assertThat(catalog.item(ItemId.of("Desc_A_C"))).map(Item::rawResource).hasValue(false);
    }

    @Test
    void derives_sinkable_from_a_solid_form_with_sink_points() {
        // S2-2 : solide ET points > 0. Un fluide a des points dans le jeu mais ne passe jamais dans le Sink.
        String zeroPoints = item("Desc_Waste_C", "RF_SOLID").replace("\"mResourceSinkPoints\":\"1\"", "\"mResourceSinkPoints\":\"0\"");
        String noPoints = item("Desc_Slug_C", "RF_SOLID").replace(",\"mResourceSinkPoints\":\"1\"", "");
        String fluidWithPoints = item("Desc_Water_C", "RF_LIQUID").replace("\"mResourceSinkPoints\":\"1\"", "\"mResourceSinkPoints\":\"5\"");

        GameCatalog catalog = load(group("FGItemDescriptor", item("Desc_A_C", "RF_SOLID"), item("Desc_B_C", "RF_SOLID"),
                        zeroPoints, noPoints, fluidWithPoints),
                group("FGBuildableManufacturer", machine("Build_M_C")),
                group("FGRecipe", recipe("Recipe_B_C", amounts("Desc_A_C", "1"), amounts("Desc_B_C", "1"), "Build_M_C")));

        assertThat(Stream.of("Desc_A_C", "Desc_Waste_C", "Desc_Slug_C", "Desc_Water_C")
                .map(id -> catalog.item(ItemId.of(id)).orElseThrow().sinkable()))
                .containsExactly(true, false, false, false);
    }

    // --- Étape 2, T3 : schematics et déblocages ---

    @Test
    void maps_schematics_with_their_type_tier_event_flag_and_unlocked_recipes() {
        GameCatalog catalog = load(Docs.withRequired(Docs.minimal()[0], Docs.minimal()[1], Docs.minimal()[2],
                group("FGSchematic", Docs.schematic("Schematic_Alt_C", "EST_Alternate", Docs.recipeUnlock("Recipe_B_C")))));

        assertThat(catalog.schematic(SchematicId.of("Schematic_Alt_C"))).hasValueSatisfying(s -> {
            assertThat(s.name()).isEqualTo("Schematic_Alt_C");
            assertThat(s.type()).isEqualTo(SchematicType.ALTERNATE);
            assertThat(s.tier()).isEqualTo(1);
            assertThat(s.event()).isFalse();
            assertThat(s.unlockedRecipes()).containsExactly(RecipeId.of("Recipe_B_C"));
        });
    }

    @Test
    void records_which_schematics_unlock_each_recipe() {
        GameCatalog catalog = load(Docs.withRequired(Docs.minimal()[0], Docs.minimal()[1], Docs.minimal()[2],
                group("FGSchematic",
                        Docs.schematic("Schematic_Alt_C", "EST_Alternate", Docs.recipeUnlock("Recipe_B_C")),
                        Docs.schematic("Schematic_MAM_C", "EST_MAM", Docs.recipeUnlock("Recipe_B_C")),
                        Docs.schematic("Schematic_Other_C", "EST_Milestone"))));

        assertThat(catalog.recipe(RecipeId.of("Recipe_B_C"))).map(Recipe::unlockedBy)
                .hasValue(Set.of(SchematicId.of("Schematic_Alt_C"), SchematicId.of("Schematic_MAM_C")));
    }

    @Test
    void exposes_the_schematics_a_schematic_grants() {
        // T3b : la milestone 9-1 accorde le schematic caché 9-1-1, qui porte les recettes du Converter.
        GameCatalog catalog = load(Docs.withRequired(Docs.minimal()[0], Docs.minimal()[1], Docs.minimal()[2],
                group("FGSchematic",
                        Docs.schematic("Schematic_9-1_C", "EST_Milestone", Docs.schematicUnlock("Schematic_9-1-1_C")),
                        Docs.schematic("Schematic_9-1-1_C", "EST_Custom", Docs.recipeUnlock("Recipe_B_C")))));

        assertThat(catalog.schematic(SchematicId.of("Schematic_9-1_C"))).map(Schematic::grantedSchematics)
                .hasValue(Set.of(SchematicId.of("Schematic_9-1-1_C")));
    }

    // --- Étape 3, T1 : schematic de démarrage (revue de T1) ---

    static String event(String schematic) {
        return schematic.replace("\"mRelevantEvents\":\"\"", "\"mRelevantEvents\":\"(EV_Christmas)\"");
    }

    @Test
    void flags_as_starting_the_ungranted_non_event_custom_schematic_that_unlocks_automated_recipes() {
        // Réel : seul Schematic_StartingRecipes_C (lingot, plaque et tige de fer). Ne le sont pas : un CUSTOM sans
        // recette automatisée (boutique AWESOME, contenus partenaires), un CUSTOM accordé (9-1-1), un CUSTOM FICSMAS.
        GameCatalog catalog = load(Docs.withRequired(Docs.minimal()[0], Docs.minimal()[1], Docs.minimal()[2],
                group("FGSchematic",
                        Docs.schematic("Schematic_Start_C", "EST_Custom", Docs.recipeUnlock("Recipe_B_C")),
                        Docs.schematic("Schematic_Shop_C", "EST_Custom"),
                        Docs.schematic("Schematic_9-1_C", "EST_Milestone", Docs.schematicUnlock("Schematic_9-1-1_C")),
                        Docs.schematic("Schematic_9-1-1_C", "EST_Custom", Docs.recipeUnlock("Recipe_B_C")),
                        event(Docs.schematic("Schematic_Ficsmas_C", "EST_Custom", Docs.recipeUnlock("Recipe_B_C"))))));

        assertThat(catalog.startingSchematics()).extracting(s -> s.id().value()).containsExactly("Schematic_Start_C");
    }

    @Test
    void rejects_several_starting_schematics() {
        // Garde « au plus un » : un second candidat signale un changement de format (le jeu n'en a qu'un).
        assertThatThrownBy(() -> load(Docs.withRequired(Docs.minimal()[0], Docs.minimal()[1], Docs.minimal()[2],
                group("FGSchematic",
                        Docs.schematic("Schematic_Start_C", "EST_Custom", Docs.recipeUnlock("Recipe_B_C")),
                        Docs.schematic("Schematic_Other_C", "EST_Custom", Docs.recipeUnlock("Recipe_B_C"))))))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageContaining("Schematic_Start_C").hasMessageContaining("Schematic_Other_C");
    }

    // --- Étape 2, T4 : puissance par recette ---

    /** Ajoute les champs de puissance variable du jeu à une recette construite par {@link Docs#recipe}. */
    static String withVariablePower(String recipe, String constant, String factor) {
        return recipe.replace("\"mManufactoringDuration\"", "\"mVariablePowerConsumptionConstant\":\"" + constant
                + "\",\"mVariablePowerConsumptionFactor\":\"" + factor + "\",\"mManufactoringDuration\"");
    }

    @Test
    void gives_a_fixed_machine_recipe_the_machine_power_even_with_variable_fields() {
        // E-15 : 2 recettes réelles (SpaceElevatorPart_10/11) portent (500, 1000) dans une machine fixe ; on les ignore.
        GameCatalog catalog = load(ITEMS, group("FGBuildableManufacturer", machine("Build_M_C")),
                group("FGRecipe", withVariablePower(
                        recipe("Recipe_B_C", amounts("Desc_A_C", "1"), amounts("Desc_B_C", "1"), "Build_M_C"), "500.000000", "1000.000000")));

        assertThat(catalog.recipe(RecipeId.of("Recipe_B_C"))).map(Recipe::power).hasValue(new PowerRange(4, 4));
    }

    /** Machine à puissance variable telle que le jeu la décrit : {@code mPowerConsumption} vaut 0. */
    static String variableMachine(String className) {
        return machine(className).replace("\"mPowerConsumption\":\"4.000000\"", "\"mPowerConsumption\":\"0.000000\"");
    }

    @Test
    void gives_a_variable_machine_recipe_its_constant_plus_factor_range() {
        // E-16 : Converter réel (100, 300) → [100, 400], moyenne en jeu 250 MW.
        GameCatalog catalog = load(ITEMS, group("FGBuildableManufacturer", machine("Build_M_C")),
                group("FGBuildableManufacturerVariablePower", variableMachine("Build_Converter_C")),
                group("FGRecipe", withVariablePower(
                        recipe("Recipe_B_C", amounts("Desc_A_C", "1"), amounts("Desc_B_C", "1"), "Build_Converter_C"), "100.000000", "300.000000")));

        assertThat(catalog.recipe(RecipeId.of("Recipe_B_C"))).map(Recipe::power).hasValue(new PowerRange(100, 400));
        assertThat(catalog.machine(MachineId.of("Build_Converter_C"))).map(Machine::powerMW).hasValue(0.0);
    }

    // --- Étape 2, T5 : recette synthétique de l'eau ---

    static final RecipeId WATER_EXTRACTION = RecipeId.of("Synthetic_WaterExtraction_C");

    @Test
    void turns_the_water_extractor_into_a_fixed_machine() {
        GameCatalog catalog = load(Docs.minimal());

        assertThat(catalog.machine(MachineId.of("Build_WaterPump_C"))).hasValueSatisfying(m -> {
            assertThat(m.name()).isEqualTo("Water Extractor");
            assertThat(m.powerMW()).isEqualTo(20.0);
        });
    }

    @Test
    void generates_the_synthetic_water_extraction_recipe() {
        // E-18 : 2000 L par cycle de 1 s = 2 m³/s = 120 m³/min, sans ingrédient, 20 MW.
        GameCatalog catalog = load(Docs.minimal());

        assertThat(catalog.recipe(WATER_EXTRACTION)).hasValueSatisfying(r -> {
            assertThat(r.synthetic()).isTrue();
            assertThat(r.alternate()).isFalse();
            assertThat(r.machine()).isEqualTo(MachineId.of("Build_WaterPump_C"));
            assertThat(r.ingredients()).isEmpty();
            assertThat(r.productRateOf(ItemId.of("Desc_Water_C"))).hasValueSatisfying(rate ->
                    assertThat(rate.isCloseTo(Rate.perMinute(120))).isTrue());
            assertThat(r.power()).isEqualTo(new PowerRange(20, 20));
        });
    }

    @Test
    void gives_the_synthetic_water_recipe_the_provenance_of_the_extractor_build_recipe() {
        // E-18 révisé : l'eau est disponible quand l'extracteur l'est (réel : Schematic_3-1_C débloque Recipe_WaterPump_C).
        GameCatalog catalog = load(Docs.minimal());

        assertThat(catalog.recipe(WATER_EXTRACTION)).map(Recipe::unlockedBy)
                .hasValue(Set.of(SchematicId.of("Schematic_PlaceholderPump_C")));
        assertThat(catalog.schematic(SchematicId.of("Schematic_PlaceholderPump_C"))).map(Schematic::unlockedRecipes)
                .hasValueSatisfying(unlocked -> assertThat(unlocked).contains(WATER_EXTRACTION));
    }

    // --- Caractérisation avant le passage aux records (étape 2, T1) : comportements actuels à préserver ---

    @Test
    void rejects_an_optional_field_explicitly_set_to_null() {
        String nullSinkPoints = item("Desc_A_C", "RF_SOLID").replace("\"mResourceSinkPoints\":\"1\"", "\"mResourceSinkPoints\":null");

        assertThatThrownBy(() -> load(group("FGItemDescriptor", nullSinkPoints, item("Desc_B_C", "RF_SOLID")),
                group("FGBuildableManufacturer", machine("Build_M_C")),
                group("FGRecipe", recipe("Recipe_B_C", amounts("Desc_A_C", "1"), amounts("Desc_B_C", "1"), "Build_M_C"))))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageContaining("mResourceSinkPoints");
    }

    @Test
    void rejects_a_json_number_where_the_game_writes_a_string() {
        String numericPower = machine("Build_M_C").replace("\"mPowerConsumption\":\"4.000000\"", "\"mPowerConsumption\":4");

        assertThatThrownBy(() -> load(ITEMS, group("FGBuildableManufacturer", numericPower),
                group("FGRecipe", recipe("Recipe_B_C", amounts("Desc_A_C", "1"), amounts("Desc_B_C", "1"), "Build_M_C"))))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageContaining("mPowerConsumption");
    }

    @Test
    void rejects_recipes_explicitly_set_to_null_inside_an_unlock_entry() {
        String schematic = group("FGSchematic", Docs.schematic("Schematic_A_C", "EST_Milestone",
                "{\"Class\":\"BP_UnlockRecipe_C\",\"mRecipes\":\"\"}", "{\"Class\":\"BP_UnlockRecipe_C\",\"mRecipes\":null}"));

        assertThatThrownBy(() -> load(Docs.withRequired(Docs.minimal()[0], Docs.minimal()[1], Docs.minimal()[2], schematic)))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageContaining("Schematic_A_C.mUnlocks[1].mRecipes is not a string but NULL");
    }

    @Test
    void rejects_a_null_entry_in_unlocks() {
        // Jackson accepterait [null] dans une liste de records : la garde actuelle le refuse, il faut la garder.
        String schematic = group("FGSchematic", Docs.schematic("Schematic_A_C", "EST_Milestone", "null"));

        assertThatThrownBy(() -> load(Docs.withRequired(Docs.minimal()[0], Docs.minimal()[1], Docs.minimal()[2], schematic)))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageContaining("Schematic_A_C")
                .hasMessageContaining("mUnlocks");
    }

    @Test
    void ignores_fields_the_loader_does_not_use() {
        String verbose = item("Desc_A_C", "RF_SOLID").replace("{\"ClassName\"",
                "{\"mStackSize\":\"SS_MEDIUM\",\"mPingColor\":{\"R\":1},\"mTags\":[1,2],\"ClassName\"");

        GameCatalog catalog = load(group("FGItemDescriptor", verbose, item("Desc_B_C", "RF_SOLID")),
                group("FGBuildableManufacturer", machine("Build_M_C")),
                group("FGRecipe", recipe("Recipe_B_C", amounts("Desc_A_C", "1"), amounts("Desc_B_C", "1"), "Build_M_C")));

        assertThat(catalog.item(ItemId.of("Desc_A_C"))).isPresent();
    }

    @Test
    void accepts_a_non_item_descriptor_that_lacks_the_item_fields() {
        // RF_INVALID (bâtiment, véhicule…) : seul mForm est lu, le reste peut manquer.
        GameCatalog catalog = load(ITEMS, group("FGBuildingDescriptor", "{\"ClassName\":\"Desc_Wall_C\",\"mForm\":\"RF_INVALID\"}"),
                group("FGBuildableManufacturer", machine("Build_M_C")),
                group("FGRecipe", recipe("Recipe_B_C", amounts("Desc_A_C", "1"), amounts("Desc_B_C", "1"), "Build_M_C")));

        assertThat(catalog.item(ItemId.of("Desc_Wall_C"))).isEmpty();
    }

    @Test
    void ignores_an_incomplete_manual_recipe_without_error() {
        // mProducedIn est lu en premier : une recette du build gun n'a pas besoin du reste.
        String manualOnly = "{\"ClassName\":\"Recipe_Wall_C\",\"mProducedIn\":\"(\\\"/Game/Equipment/BuildGun/BP_BuildGun.BP_BuildGun_C\\\")\"}";

        GameCatalog catalog = load(ITEMS, group("FGBuildableManufacturer", machine("Build_M_C")),
                group("FGRecipe", manualOnly,
                        recipe("Recipe_B_C", amounts("Desc_A_C", "1"), amounts("Desc_B_C", "1"), "Build_M_C")));

        assertThat(catalog.recipes()).filteredOn(r -> !r.synthetic()).extracting(r -> r.id().value()).containsExactly("Recipe_B_C");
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
