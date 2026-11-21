package com.satisfactorycopilot.gamedata;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UnrealStructParserTest {

    /** Ingrédients réels de la recette Computer. */
    static final String COMPUTER_INGREDIENTS =
            "((ItemClass=\"/Script/Engine.BlueprintGeneratedClass'/Game/FactoryGame/Resource/Parts/CircuitBoard/Desc_CircuitBoard.Desc_CircuitBoard_C'\",Amount=4),"
            + "(ItemClass=\"/Script/Engine.BlueprintGeneratedClass'/Game/FactoryGame/Resource/Parts/Cable/Desc_Cable.Desc_Cable_C'\",Amount=8),"
            + "(ItemClass=\"/Script/Engine.BlueprintGeneratedClass'/Game/FactoryGame/Resource/Parts/Plastic/Desc_Plastic.Desc_Plastic_C'\",Amount=16))";

    @Test
    void parses_item_amounts_in_order() {
        assertThat(UnrealStructParser.parseItemAmounts(COMPUTER_INGREDIENTS)).containsExactly(
                new RawItemAmount("Desc_CircuitBoard_C", 4),
                new RawItemAmount("Desc_Cable_C", 8),
                new RawItemAmount("Desc_Plastic_C", 16));
    }

    @Test
    void keeps_raw_fluid_amounts_untouched() {
        String crudeOil = "((ItemClass=\"/Script/Engine.BlueprintGeneratedClass'/Game/FactoryGame/Resource/RawResources/CrudeOil/Desc_LiquidOil.Desc_LiquidOil_C'\",Amount=3000))";

        assertThat(UnrealStructParser.parseItemAmounts(crudeOil))
                .containsExactly(new RawItemAmount("Desc_LiquidOil_C", 3000));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"()", "  ", "( )", "(())"})
    void returns_nothing_for_empty_input(String raw) {
        assertThat(UnrealStructParser.parseItemAmounts(raw)).isEmpty();
        assertThat(UnrealStructParser.parseClassNames(raw)).isEmpty();
    }

    @Test
    void fails_loudly_when_an_entry_cannot_be_parsed() {
        String corrupted = "((ItemClass=\"/Game/Desc_Cable.Desc_Cable_C'\",Amount=8),(ItemClass=\"???\",Amount=abc))";

        assertThatThrownBy(() -> UnrealStructParser.parseItemAmounts(corrupted))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageContaining("Parsed 1 of 2");
    }

    @ParameterizedTest
    @ValueSource(strings = {"1.5", "12abc"})
    void fails_loudly_instead_of_truncating_an_amount_that_is_not_an_integer(String amount) {
        String raw = "((ItemClass=\"/Game/Desc_Cable.Desc_Cable_C'\",Amount=" + amount + "))";

        assertThatThrownBy(() -> UnrealStructParser.parseItemAmounts(raw))
                .isInstanceOf(GameDataFormatException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"None", "((itemclass=\"/Game/Desc_Cable.Desc_Cable_C'\",amount=8))"})
    void fails_loudly_when_a_non_empty_amount_list_has_no_item_class_key(String raw) {
        assertThatThrownBy(() -> UnrealStructParser.parseItemAmounts(raw))
                .isInstanceOf(GameDataFormatException.class);
    }

    @Test
    void reports_an_overflowing_amount_as_a_format_error() {
        String huge = "((ItemClass=\"/Game/Desc_Cable.Desc_Cable_C'\",Amount=99999999999999999999))";

        assertThatThrownBy(() -> UnrealStructParser.parseItemAmounts(huge))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageContaining("99999999999999999999");
    }

    @Test
    void fails_loudly_when_the_key_spacing_changes_instead_of_returning_nothing() {
        String spaced = "((ItemClass = \"/Game/Desc_Cable.Desc_Cable_C'\",Amount=8))";

        assertThatThrownBy(() -> UnrealStructParser.parseItemAmounts(spaced))
                .isInstanceOf(GameDataFormatException.class)
                .hasMessageContaining("Parsed 0 of 1");
    }

    @Test
    void extracts_class_names_from_produced_in() {
        String producedIn = "(\"/Game/FactoryGame/Buildable/Factory/ManufacturerMk1/Build_ManufacturerMk1.Build_ManufacturerMk1_C\","
                + "\"/Game/FactoryGame/Buildable/-Shared/WorkBench/BP_WorkBenchComponent.BP_WorkBenchComponent_C\","
                + "\"/Script/FactoryGame.FGBuildableAutomatedWorkBench\")";

        assertThat(UnrealStructParser.parseClassNames(producedIn)).containsExactly(
                "Build_ManufacturerMk1_C", "BP_WorkBenchComponent_C", "FGBuildableAutomatedWorkBench");
    }

    @Test
    void fails_loudly_when_a_non_empty_class_list_yields_no_name() {
        // Sinon mProducedIn ou mUnlocks.mRecipes deviendraient vides sans bruit (alternatives perdues).
        String unquoted = "(/Game/Recipes/Recipe_X.Recipe_X_C,/Game/Recipes/Recipe_Y.Recipe_Y_C)";

        assertThatThrownBy(() -> UnrealStructParser.parseClassNames(unquoted))
                .isInstanceOf(GameDataFormatException.class);
    }

    @Test
    void extracts_class_names_ending_with_an_apostrophe() {
        // Format de mUnlocks.mRecipes dans les schematics
        String recipes = "(\"/Script/Engine.BlueprintGeneratedClass'/Game/FactoryGame/Recipes/AlternateRecipes/Parts/Recipe_Alternate_Wire_2.Recipe_Alternate_Wire_2_C'\")";

        assertThat(UnrealStructParser.parseClassNames(recipes)).containsExactly("Recipe_Alternate_Wire_2_C");
    }
}
