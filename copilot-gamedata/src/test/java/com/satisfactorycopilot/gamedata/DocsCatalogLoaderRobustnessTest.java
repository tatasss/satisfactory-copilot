package com.satisfactorycopilot.gamedata;

import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.Item;
import com.satisfactorycopilot.domain.MachineId;
import com.satisfactorycopilot.domain.RecipeId;
import com.satisfactorycopilot.domain.Schematic;
import com.satisfactorycopilot.domain.SchematicId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static com.satisfactorycopilot.gamedata.Docs.amounts;
import static com.satisfactorycopilot.gamedata.Docs.group;
import static com.satisfactorycopilot.gamedata.Docs.item;
import static com.satisfactorycopilot.gamedata.Docs.load;
import static com.satisfactorycopilot.gamedata.Docs.loadExactly;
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
        assertThat(load(Docs.minimal()).recipes()).filteredOn(r -> !r.synthetic()).hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"FGRecipe", "FGSchematic", "FGItemDescriptor", "FGResourceDescriptor",
            "FGBuildableManufacturer", "FGBuildableManufacturerVariablePower", "FGCustomizationRecipe", "FGBuildableWaterPump"})
    void fails_when_a_required_native_class_is_missing_for_example_after_a_rename(String nativeClass) {
        String[] renamed = Arrays.stream(Docs.complete())
                .map(g -> g.replace("FactoryGame." + nativeClass + "'", "FactoryGame." + nativeClass + "Renamed'"))
                .toArray(String[]::new);

        assertThatThrownBy(() -> loadExactly(renamed))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageContaining(nativeClass);
    }

    @ParameterizedTest
    @ValueSource(strings = {"FGSchematic", "FGBuildableManufacturerVariablePower"})
    void fails_when_a_required_native_class_has_no_class(String nativeClass) {
        String[] emptied = Arrays.stream(Docs.complete())
                .map(g -> g.contains("FactoryGame." + nativeClass + "'") ? group(nativeClass) : g)
                .toArray(String[]::new);

        assertThatThrownBy(() -> loadExactly(emptied))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageContaining(nativeClass);
    }

    @Test
    void fails_when_no_automated_recipe_is_found() {
        assertThatThrownBy(() -> load(
                group("FGItemDescriptor", item("Desc_A_C", "RF_SOLID"), item("Desc_B_C", "RF_SOLID")),
                group("FGBuildableManufacturer", machine("Build_M_C")),
                group("FGRecipe", recipe("Recipe_B_C", amounts("Desc_A_C", "1"), amounts("Desc_B_C", "1"), "BP_WorkBenchComponent_C"))))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageContaining("No automated recipe");
    }

    @Test
    void rejects_a_recipe_produced_in_a_building_that_is_neither_a_machine_nor_a_known_manual_one() {
        // Monde fermé (B-16) : un nouveau type de machine ajouté par un patch ne doit pas faire disparaître ses recettes.
        assertThatThrownBy(() -> load(
                group("FGItemDescriptor", item("Desc_A_C", "RF_SOLID"), item("Desc_B_C", "RF_SOLID")),
                group("FGBuildableManufacturer", machine("Build_M_C")),
                group("FGRecipe", recipe("Recipe_B_C", amounts("Desc_A_C", "1"), amounts("Desc_B_C", "1"), "Build_NewMachine_C"))))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageContaining("FGRecipe[0] Recipe_B_C is produced in unknown buildings [Build_NewMachine_C]");
    }

    /** Schematic d'alternative réaliste, pour que mType et mRecipes soient réellement lus. */
    static final String ALTERNATE_SCHEMATIC = group("FGSchematic",
            Docs.schematic("Schematic_Alt_C", "EST_Alternate", Docs.recipeUnlock("Recipe_B_C")));

    @ParameterizedTest
    @ValueSource(strings = {"ClassName", "mDisplayName", "mForm", "mIngredients", "mProduct", "mProducedIn",
            "mManufactoringDuration", "mPowerConsumption", "mResourceSinkPoints", "mType", "mRecipes"})
    void rejects_a_text_field_that_became_an_array_instead_of_reading_it_as_empty(String field) {
        // JsonNode.asText("") renverrait "" : par ex. toutes les recettes perdraient leurs ingrédients sans bruit.
        String[] groups = Arrays.stream(Docs.withRequired(Stream.concat(Stream.of(Docs.minimal()), Stream.of(ALTERNATE_SCHEMATIC))
                        .toArray(String[]::new)))
                .map(g -> g.replaceAll("\"" + field + "\":\"(?:[^\"\\\\]|\\\\.)*\"", "\"" + field + "\":[]"))
                .toArray(String[]::new);

        assertThatThrownBy(() -> loadExactly(groups))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageContaining(field);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ClassName", "mDisplayName", "mIngredients", "mProduct", "mProducedIn",
            "mManufactoringDuration", "mPowerConsumption", "mType"})
    void rejects_a_required_field_that_was_removed_for_example_by_a_rename(String field) {
        // Un champ renommé par un patch est absent : il ne doit pas être lu comme "" (B-21).
        String value = "\"" + field + "\":\"(?:[^\"\\\\]|\\\\.)*\"";
        String[] groups = Arrays.stream(Docs.withRequired(Stream.concat(Stream.of(Docs.minimal()), Stream.of(ALTERNATE_SCHEMATIC))
                        .toArray(String[]::new)))
                .map(g -> g.replaceAll("," + value + "|" + value + ",", ""))
                .toArray(String[]::new);

        assertThatThrownBy(() -> loadExactly(groups))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageContaining(field);
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"mUnlocks\":\"(x)\",", "\"mUnlocks\":null,", "\"mUnlocks\":{},", "\"mUnlocks\":[\"x\"],", ""})
    void rejects_unlocks_that_are_not_an_array_of_objects_or_are_missing(String unlocks) {
        // Sinon le parcours ne voit rien et aucune recette n'est marquée alternative, sans bruit (B-23).
        String schematic = group("FGSchematic", "{" + unlocks + "\"ClassName\":\"Schematic_Alt_C\",\"mDisplayName\":\"Alt\","
                + "\"mType\":\"EST_Alternate\",\"mTechTier\":\"1\",\"mRelevantEvents\":\"\"}");

        assertThatThrownBy(() -> load(Docs.withRequired(Docs.minimal()[0], Docs.minimal()[1], Docs.minimal()[2], schematic)))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageContaining("Schematic_Alt_C")
                .hasMessageContaining("mUnlocks");
    }

    @Test
    void fails_when_alternate_schematics_exist_but_no_recipe_ends_up_alternate() {
        // Garde globale (B-24). mRecipes renommé est attrapé plus tôt par le monde fermé des déblocages (E-10) ; reste
        // le cas des déblocages de disque dur reclassés dans une classe CONNUE sans recettes. Une valeur EST_Alternate
        // remplacée par un autre type connu n'est PAS vue ici : c'est le second signal B-24b (test suivant).
        String renamedRecipes = ALTERNATE_SCHEMATIC.replace("\"Class\":\"BP_UnlockRecipe_C\"", "\"Class\":\"BP_UnlockInfoOnly_C\"");

        assertThatThrownBy(() -> load(Docs.withRequired(Docs.minimal()[0], Docs.minimal()[1], Docs.minimal()[2], renamedRecipes)))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageContaining("EST_Alternate");
    }

    @Test
    void fails_when_alternate_named_recipes_exist_but_none_is_alternate_for_example_after_a_type_change() {
        // Second signal (B-24b). Une valeur de mType inconnue est attrapée plus tôt par le monde fermé (E-09) ; reste
        // le cas d'un autre type CONNU : les disques durs reclassés, B-24 ne voit alors aucun schematic « déclaré ».
        String renamedType = ALTERNATE_SCHEMATIC.replace("EST_Alternate", "EST_HardDrive")
                .replace("Recipe_B.Recipe_B_C", "Recipe_Alternate_B.Recipe_Alternate_B_C");

        assertThatThrownBy(() -> load(Docs.withRequired(Docs.minimal()[0], Docs.minimal()[1],
                group("FGRecipe", recipe("Recipe_Alternate_B_C", amounts("Desc_A_C", "1"), amounts("Desc_B_C", "1"), "Build_M_C")),
                renamedType)))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageContaining("Recipe_Alternate_* recipes exist but none is alternate");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"[] | mRecipes is not a string", "\"(/Game/Recipes/Recipe_B.Recipe_B_C)\" | No class name found"})
    void rejects_a_broken_recipe_list_in_any_schematic_not_only_alternates(String recipes, String expected) {
        // B-28 : l'étape 2 lira les déblocages de tous les schematics ; un format cassé doit se voir partout.
        String milestone = group("FGSchematic", Docs.schematic("Schematic_Milestone_C", "EST_Milestone",
                "{\"Class\":\"BP_UnlockRecipe_C\",\"mRecipes\":" + recipes + "}"));

        assertThatThrownBy(() -> load(Docs.withRequired(Docs.minimal()[0], Docs.minimal()[1], Docs.minimal()[2], milestone)))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageContaining(expected);
    }

    @Test
    void marks_the_recipe_unlocked_by_an_alternate_schematic_as_alternate() {
        GameCatalog catalog = load(Docs.withRequired(Docs.minimal()[0], Docs.minimal()[1], Docs.minimal()[2], ALTERNATE_SCHEMATIC));

        assertThat(catalog.recipe(RecipeId.of("Recipe_B_C"))).hasValueSatisfying(r -> assertThat(r.alternate()).isTrue());
    }

    @ParameterizedTest(name = "{1} removed from {0}")
    @CsvSource({
            "FGItemDescriptor, ClassName", "FGItemDescriptor, mDisplayName",
            "FGBuildableManufacturer, ClassName", "FGBuildableManufacturer, mDisplayName",
            "FGRecipe, ClassName", "FGRecipe, mDisplayName",
            "FGSchematic, mType"})
    void rejects_a_shared_required_field_removed_from_a_single_kind_of_class(String nativeClass, String field) {
        // B-29a : retiré de tous les groupes, ClassName/mDisplayName échoueraient toujours sur le premier item lu.
        String value = "\"" + field + "\":\"(?:[^\"\\\\]|\\\\.)*\"";
        String[] groups = Arrays.stream(Docs.complete())
                .map(g -> g.contains("FactoryGame." + nativeClass + "'") ? g.replaceAll("," + value + "|" + value + ",", "") : g)
                .toArray(String[]::new);

        assertThatThrownBy(() -> loadExactly(groups))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageContaining(field + " is missing");
    }

    @Test
    void fails_when_solids_exist_but_none_has_sink_points_for_example_after_a_field_rename() {
        // Garde globale (T2) : mResourceSinkPoints renommé ⇒ 0 partout ⇒ sinkable faux partout, sans bruit.
        String renamed = ",\"mResourceSinkPoints\":\"1\"";
        assertThatThrownBy(() -> load(
                group("FGItemDescriptor", item("Desc_A_C", "RF_SOLID").replace(renamed, ""), item("Desc_B_C", "RF_SOLID").replace(renamed, "")),
                group("FGResourceDescriptor", item("Desc_Ore_C", "RF_SOLID").replace(renamed, "")),
                group("FGBuildableManufacturer", machine("Build_M_C")),
                group("FGRecipe", recipe("Recipe_B_C", amounts("Desc_A_C", "1"), amounts("Desc_B_C", "1"), "Build_M_C"))))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageContaining("mResourceSinkPoints");
    }

    @Test
    void does_not_require_sink_points_when_there_is_no_solid_at_all() {
        GameCatalog catalog = load(
                group("FGItemDescriptor", item("Desc_A_C", "RF_LIQUID"), item("Desc_B_C", "RF_GAS")),
                group("FGResourceDescriptor", item("Desc_Water_C", "RF_LIQUID")),
                group("FGBuildableManufacturer", machine("Build_M_C")),
                group("FGRecipe", recipe("Recipe_B_C", amounts("Desc_A_C", "1000"), amounts("Desc_B_C", "1000"), "Build_M_C")));

        assertThat(catalog.items()).noneMatch(Item::sinkable);
    }

    // --- Étape 2, T3 : mondes fermés des schematics ---

    @Test
    void rejects_an_unknown_schematic_type_and_names_the_schematic() {
        assertThatThrownBy(() -> load(Docs.withRequired(Docs.minimal()[0], Docs.minimal()[1], Docs.minimal()[2],
                group("FGSchematic", Docs.schematic("Schematic_New_C", "EST_Seasonal")))))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageContaining("FGSchematic[0] Schematic_New_C.mType")
                .hasMessageContaining("EST_Seasonal");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
            "{\"Class\":\"BP_UnlockFuture_C\"}                    | mUnlocks[0].Class is not a known unlock class: BP_UnlockFuture_C",
            "{\"Class\":\"BP_UnlockRecipe_C\"}                    | mUnlocks[0].mRecipes is missing",
            "{\"Class\":\"BP_UnlockBlueprints_C\",\"mOther\":\"x\"} | mUnlocks[0].mRecipes is missing"})
    void rejects_unknown_unlock_classes_and_recipe_unlocks_without_recipes(String unlock, String expected) {
        // Monde fermé sur la Class des déblocages (E-10) : 23 classes connues, 2 portent des recettes.
        assertThatThrownBy(() -> load(Docs.withRequired(Docs.minimal()[0], Docs.minimal()[1], Docs.minimal()[2],
                group("FGSchematic", Docs.schematic("Schematic_A_C", "EST_Milestone", unlock.strip())))))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageContaining("Schematic_A_C." + expected.strip());
    }

    @Test
    void rejects_an_unlock_targeting_a_recipe_that_does_not_exist() {
        // Monde fermé des cibles : sans lui, un chemin de recette changé par un patch serait ignoré en silence.
        assertThatThrownBy(() -> load(Docs.withRequired(Docs.minimal()[0], Docs.minimal()[1], Docs.minimal()[2],
                group("FGSchematic", Docs.schematic("Schematic_A_C", "EST_Milestone", Docs.recipeUnlock("Recipe_B_C", "Recipe_Ghost_C"))))))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageContaining("Schematic_A_C.mUnlocks[0].mRecipes")
                .hasMessageContaining("Recipe_Ghost_C");
    }

    @Test
    void accepts_unlocks_targeting_manual_and_customization_recipes_but_keeps_only_automated_ones() {
        // Relevé réel : 106 cibles sont des FGCustomizationRecipe (matériaux, cosmétiques), d'autres des recettes manuelles.
        GameCatalog catalog = load(Docs.withRequired(Docs.minimal()[0], Docs.minimal()[1], Docs.minimal()[2],
                group("FGRecipe", recipe("Recipe_Wall_C", "", "", "BP_BuildGun_C")),
                group("FGCustomizationRecipe", "{\"ClassName\":\"Recipe_Material_Glass_C\"}"),
                group("FGSchematic", Docs.schematic("Schematic_A_C", "EST_Milestone",
                        Docs.recipeUnlock("Recipe_B_C", "Recipe_Wall_C", "Recipe_Material_Glass_C")))));

        assertThat(catalog.schematic(SchematicId.of("Schematic_A_C"))).map(Schematic::unlockedRecipes)
                .hasValue(Set.of(RecipeId.of("Recipe_B_C")));
    }

    @Test
    void fails_when_an_automated_recipe_is_unlocked_by_no_schematic() {
        // Invariant de déblocage (E-12) : détecte une perte PARTIELLE des déblocages, ce que B-24/B-24b ne font pas.
        assertThatThrownBy(() -> load(Docs.withRequired(Docs.minimal()[0], Docs.minimal()[1],
                group("FGRecipe",
                        recipe("Recipe_B_C", amounts("Desc_A_C", "1"), amounts("Desc_B_C", "1"), "Build_M_C"),
                        recipe("Recipe_Orphan_C", amounts("Desc_A_C", "2"), amounts("Desc_B_C", "1"), "Build_M_C")),
                group("FGSchematic", Docs.schematic("Schematic_A_C", "EST_Milestone", Docs.recipeUnlock("Recipe_B_C"))))))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageContaining("Recipe_Orphan_C")
                .hasMessageContaining("unlocked by no schematic");
    }

    @ParameterizedTest
    @ValueSource(strings = {"EV_Christmas", "(christmas)", "(EV_Christmas", "Christmas"})
    void rejects_relevant_events_outside_the_unreal_enum_list_format(String events) {
        String schematic = Docs.schematic("Schematic_A_C", "EST_Custom", Docs.recipeUnlock("Recipe_B_C"))
                .replace("\"mRelevantEvents\":\"\"", "\"mRelevantEvents\":\"" + events + "\"");

        assertThatThrownBy(() -> load(Docs.withRequired(Docs.minimal()[0], Docs.minimal()[1], Docs.minimal()[2],
                group("FGSchematic", schematic))))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageContaining("Schematic_A_C.mRelevantEvents");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"'' | false", "(EV_Christmas) | true", "(EV_Christmas,EV_Spring) | true"})
    void flags_event_schematics(String events, boolean expected) {
        String schematic = Docs.schematic("Schematic_A_C", "EST_Custom", Docs.recipeUnlock("Recipe_B_C"))
                .replace("\"mRelevantEvents\":\"\"", "\"mRelevantEvents\":\"" + events + "\"");

        GameCatalog catalog = load(Docs.withRequired(Docs.minimal()[0], Docs.minimal()[1], Docs.minimal()[2],
                group("FGSchematic", schematic)));

        assertThat(catalog.schematic(SchematicId.of("Schematic_A_C"))).map(Schematic::event).hasValue(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "1.5", "-1", "", "99999999999"})
    void rejects_a_tech_tier_that_is_not_a_non_negative_integer(String tier) {
        String schematic = Docs.schematic("Schematic_A_C", "EST_Milestone", Docs.recipeUnlock("Recipe_B_C"))
                .replace("\"mTechTier\":\"1\"", "\"mTechTier\":\"" + tier + "\"");

        assertThatThrownBy(() -> load(Docs.withRequired(Docs.minimal()[0], Docs.minimal()[1], Docs.minimal()[2],
                group("FGSchematic", schematic))))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageContaining("Schematic_A_C.mTechTier");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
            "{\"Class\":\"BP_UnlockSchematic_C\"} | mUnlocks[1].mSchematics is missing",
            "{\"Class\":\"BP_UnlockSchematic_C\",\"mSchematics\":\"(\\\"/Game/Schematics/Schematic_Ghost.Schematic_Ghost_C'\\\")\"} | mUnlocks[1].mSchematics targets unknown schematics [Schematic_Ghost_C]"})
    void rejects_schematic_grants_without_targets_or_with_unknown_targets(String unlock, String expected) {
        // T3b : monde fermé sur les accords (E-21, E-22), situé dans le décodeur.
        assertThatThrownBy(() -> load(Docs.withRequired(Docs.minimal()[0], Docs.minimal()[1], Docs.minimal()[2],
                group("FGSchematic", Docs.schematic("Schematic_A_C", "EST_Milestone", Docs.recipeUnlock("Recipe_B_C"), unlock.strip())))))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageContaining("FGSchematic[0] Schematic_A_C." + expected.strip());
    }

    @Test
    void accepts_an_empty_grant_list() {
        GameCatalog catalog = load(Docs.withRequired(Docs.minimal()[0], Docs.minimal()[1], Docs.minimal()[2],
                group("FGSchematic", Docs.schematic("Schematic_A_C", "EST_Milestone", Docs.recipeUnlock("Recipe_B_C"),
                        "{\"Class\":\"BP_UnlockSchematic_C\",\"mSchematics\":\"()\"}"))));

        assertThat(catalog.schematic(SchematicId.of("Schematic_A_C"))).map(Schematic::grantedSchematics).hasValue(Set.of());
    }

    // --- Étape 2, T4 : puissance des machines variables ---

    @ParameterizedTest
    @ValueSource(strings = {"mVariablePowerConsumptionConstant", "mVariablePowerConsumptionFactor"})
    void requires_both_variable_power_fields_for_a_variable_machine_recipe(String missing) {
        String recipe = DocsCatalogLoaderContractTest.withVariablePower(
                recipe("Recipe_B_C", amounts("Desc_A_C", "1"), amounts("Desc_B_C", "1"), "Build_Converter_C"), "100.000000", "300.000000")
                .replaceAll("\"" + missing + "\":\"[^\"]*\",", "");

        assertThatThrownBy(() -> load(
                group("FGItemDescriptor", item("Desc_A_C", "RF_SOLID"), item("Desc_B_C", "RF_SOLID")),
                group("FGBuildableManufacturer", machine("Build_M_C")),
                group("FGBuildableManufacturerVariablePower", DocsCatalogLoaderContractTest.variableMachine("Build_Converter_C")),
                group("FGRecipe", recipe)))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageContaining("FGRecipe[0] Recipe_B_C." + missing + " is missing");
    }

    @ParameterizedTest(name = "constant={0}, factor={1}")
    @CsvSource({"100.000000, -300.000000", "abc, 300.000000", "100.000000, NaN"})
    void rejects_variable_power_values_that_do_not_form_a_valid_range(String constant, String factor) {
        String recipe = DocsCatalogLoaderContractTest.withVariablePower(
                recipe("Recipe_B_C", amounts("Desc_A_C", "1"), amounts("Desc_B_C", "1"), "Build_Converter_C"), constant, factor);

        assertThatThrownBy(() -> load(
                group("FGItemDescriptor", item("Desc_A_C", "RF_SOLID"), item("Desc_B_C", "RF_SOLID")),
                group("FGBuildableManufacturer", machine("Build_M_C")),
                group("FGBuildableManufacturerVariablePower", DocsCatalogLoaderContractTest.variableMachine("Build_Converter_C")),
                group("FGRecipe", recipe)))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageContaining("Recipe_B_C");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {"same native class | FGBuildableManufacturer", "fixed and variable | FGBuildableManufacturerVariablePower"})
    void rejects_a_machine_declared_twice_as_a_format_error(String label, String secondGroup) {
        assertThatThrownBy(() -> load(
                group("FGItemDescriptor", item("Desc_A_C", "RF_SOLID"), item("Desc_B_C", "RF_SOLID")),
                group("FGBuildableManufacturer", machine("Build_M_C")),
                group(secondGroup.strip(), machine("Build_M_C")),
                // Champs de puissance variable fournis : sinon le décodeur s'arrêterait avant le doublon (cas « variable »).
                group("FGRecipe", DocsCatalogLoaderContractTest.withVariablePower(
                        recipe("Recipe_B_C", amounts("Desc_A_C", "1"), amounts("Desc_B_C", "1"), "Build_M_C"), "100.000000", "300.000000"))))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageContaining("Machine declared twice: Build_M_C");
    }

    // --- Étape 2, T5 : recette synthétique de l'eau ---

    static final String PUMP = group("FGBuildableWaterPump", Docs.waterPump());
    static final String PUMP_BUILD = recipe("Recipe_WaterPump_C", "", amounts("Desc_WaterPump_C", "1"), "BP_BuildGun_C");

    static Stream<Arguments> extractor_build_recipe_problems() {
        String unlocksB = Docs.schematic("Schematic_A_C", "EST_Milestone", Docs.recipeUnlock("Recipe_B_C"));
        return Stream.of(
                Arguments.of("no build recipe", group("FGRecipe", recipe("Recipe_B_C",
                        amounts("Desc_A_C", "1"), amounts("Desc_B_C", "1"), "Build_M_C")), group("FGSchematic", unlocksB), "no build recipe"),
                Arguments.of("two build recipes", group("FGRecipe", recipe("Recipe_B_C", amounts("Desc_A_C", "1"), amounts("Desc_B_C", "1"), "Build_M_C"),
                                PUMP_BUILD, PUMP_BUILD.replace("Recipe_WaterPump_C", "Recipe_WaterPump2_C")),
                        group("FGSchematic", Docs.schematic("Schematic_A_C", "EST_Milestone",
                                Docs.recipeUnlock("Recipe_B_C", "Recipe_WaterPump_C", "Recipe_WaterPump2_C"))), "several build recipes"),
                Arguments.of("build recipe never unlocked", group("FGRecipe", recipe("Recipe_B_C", amounts("Desc_A_C", "1"),
                        amounts("Desc_B_C", "1"), "Build_M_C"), PUMP_BUILD), group("FGSchematic", unlocksB), "unlocked by no schematic"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("extractor_build_recipe_problems")
    void fails_when_the_extractor_build_recipe_is_missing_ambiguous_or_never_unlocked(String label, String recipes,
                                                                                       String schematics, String expected) {
        // E-18 : sans cette garde, l'eau synthétique aurait une provenance vide et deviendrait inatteignable (D-05).
        assertThatThrownBy(() -> load(Docs.withRequired(Docs.minimal()[0], Docs.minimal()[1], recipes, schematics, PUMP)))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageContaining("Build_WaterPump_C")
                .hasMessageContaining(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "(\\\"/Game/Resource/Desc_LiquidOil.Desc_LiquidOil_C'\\\")",
            "(\\\"/Game/Resource/Desc_Water.Desc_Water_C'\\\",\\\"/Game/Resource/Desc_LiquidOil.Desc_LiquidOil_C'\\\")",
            "()"})
    void rejects_an_extractor_allowed_to_extract_anything_but_exactly_water(String allowed) {
        // E-19 : un patch qui rendrait l'extracteur multi-ressource doit se voir.
        String pump = group("FGBuildableWaterPump", Docs.waterPump().replace(
                "\"mAllowedResources\":\"(\\\"/Game/Resource/Desc_Water.Desc_Water_C'\\\")\"", "\"mAllowedResources\":\"" + allowed + "\""));

        assertThatThrownBy(() -> load(Docs.withRequired(Docs.minimal()[0], Docs.minimal()[1], Docs.minimal()[2], pump,
                group("FGRecipe", PUMP_BUILD))))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageContaining("Build_WaterPump_C.mAllowedResources");
    }

    @ParameterizedTest
    @ValueSource(strings = {",\"mOnlyAllowCertainResources\":\"False\"", ""})
    void rejects_an_extractor_not_restricted_to_its_allowed_resources(String flag) {
        // E-19 : avec mOnlyAllowCertainResources à False (ou absent), l'extracteur extrairait tout, liste ou pas.
        String pump = group("FGBuildableWaterPump", Docs.waterPump().replace(",\"mOnlyAllowCertainResources\":\"True\"", flag));

        assertThatThrownBy(() -> load(Docs.withRequired(Docs.minimal()[0], Docs.minimal()[1], Docs.minimal()[2], pump,
                group("FGRecipe", PUMP_BUILD))))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageContaining("Build_WaterPump_C.mOnlyAllowCertainResources");
    }

    @Test
    void rejects_more_than_one_water_extractor() {
        // Une seule recette synthétique Synthetic_WaterExtraction_C : deux extracteurs la produiraient deux fois.
        String twoPumps = group("FGBuildableWaterPump", Docs.waterPump(), Docs.waterPump().replace("Build_WaterPump_C", "Build_WaterPumpMk2_C"));

        assertThatThrownBy(() -> load(Docs.withRequired(Docs.minimal()[0], Docs.minimal()[1], Docs.minimal()[2], twoPumps,
                group("FGRecipe", PUMP_BUILD))))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageContaining("FGBuildableWaterPump")
                .hasMessageContaining("exactly one");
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
                group("FGResourceDescriptor", item("Desc_Ore_C", "RF_SOLID")),
                group("FGBuildableManufacturer", machine("Build_M_C")),
                group("FGRecipe", recipe("Recipe_B_C", amounts("Desc_A_C", "1"), amounts("Desc_B_C", "1"), "Build_M_C")));

        assertThat(catalog.items()).extracting(i -> i.id().value())
                .containsExactlyElementsOf(Stream.concat(names.stream(), Stream.of("Desc_Ore_C", "Desc_Water_C")).toList());
    }

    @Test
    void lists_fixed_power_machines_before_variable_power_ones_whatever_the_file_order() {
        GameCatalog catalog = load(
                group("FGItemDescriptor", item("Desc_A_C", "RF_SOLID"), item("Desc_B_C", "RF_SOLID")),
                group("FGBuildableManufacturerVariablePower", machine("Build_V_C")),
                group("FGBuildableManufacturer", machine("Build_M_C")),
                group("FGRecipe", recipe("Recipe_B_C", amounts("Desc_A_C", "1"), amounts("Desc_B_C", "1"), "Build_M_C")));

        // Ordre : machines fixes, puis variables, puis l'extracteur d'eau (T5, ajouté par Docs).
        assertThat(catalog.machines()).extracting(m -> m.id().value()).containsExactly("Build_M_C", "Build_V_C", "Build_WaterPump_C");
    }

    @Test
    void names_the_catalog_as_context_without_repeating_the_domain_prefix() {
        String recipe = recipe("Recipe_B_C", amounts("Desc_A_C", "1"), amounts("Desc_B_C", "1"), "Build_M_C");

        assertThatThrownBy(() -> load(
                group("FGItemDescriptor", item("Desc_A_C", "RF_SOLID"), item("Desc_B_C", "RF_SOLID")),
                group("FGBuildableManufacturer", machine("Build_M_C")),
                group("FGRecipe", recipe, recipe)))
                .hasMessage("GameCatalog: Duplicate recipe id: Recipe_B_C");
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
