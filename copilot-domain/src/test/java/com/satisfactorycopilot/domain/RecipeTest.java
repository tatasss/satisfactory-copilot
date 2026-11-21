package com.satisfactorycopilot.domain;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class RecipeTest {

    static final ItemId CRUDE_OIL = ItemId.of("Desc_LiquidOil_C");
    static final ItemId PLASTIC = ItemId.of("Desc_Plastic_C");
    static final ItemId HEAVY_OIL_RESIDUE = ItemId.of("Desc_HeavyOilResidue_C");

    /** Données réelles du jeu (fluides déjà normalisés en m³). */
    static Recipe plastic() {
        return new Recipe(
                RecipeId.of("Recipe_Plastic_C"), "Plastic", MachineId.of("Build_OilRefinery_C"), 6.0,
                List.of(new ItemAmount(CRUDE_OIL, 3)),
                List.of(new ItemAmount(PLASTIC, 2), new ItemAmount(HEAVY_OIL_RESIDUE, 1)),
                false, Set.of(), new PowerRange(30, 30), false);
    }

    @Test
    void rejects_a_recipe_that_is_both_synthetic_and_alternate() {
        // Une recette synthétique n'existe pas dans le jeu : aucun disque dur ne peut la débloquer (E-20).
        assertThatIllegalArgumentException().isThrownBy(() -> new Recipe(RecipeId.of("Synthetic_WaterExtraction_C"), "Water",
                        MachineId.of("Build_WaterPump_C"), 1, List.of(), List.of(new ItemAmount(CRUDE_OIL, 2)), true, Set.of(),
                        new PowerRange(20, 20), true))
                .withMessageContaining("synthetic");
    }

    @Test
    void computes_product_rates_at_full_clock_including_by_products() {
        Recipe recipe = plastic();

        assertThat(recipe.productRateOf(PLASTIC)).hasValueSatisfying(r ->
                assertThat(r.isCloseTo(Rate.perMinute(20))).isTrue());
        assertThat(recipe.productRateOf(HEAVY_OIL_RESIDUE)).hasValueSatisfying(r ->
                assertThat(r.isCloseTo(Rate.perMinute(10))).isTrue());
    }

    @Test
    void computes_ingredient_rates_at_full_clock() {
        assertThat(plastic().ingredientRateOf(CRUDE_OIL)).hasValueSatisfying(r ->
                assertThat(r.isCloseTo(Rate.perMinute(30))).isTrue());
    }

    @Test
    void knows_what_it_produces_and_consumes() {
        Recipe recipe = plastic();

        assertThat(recipe.produces(HEAVY_OIL_RESIDUE)).isTrue();
        assertThat(recipe.consumes(CRUDE_OIL)).isTrue();
        assertThat(recipe.produces(CRUDE_OIL)).isFalse();
        assertThat(recipe.productRateOf(CRUDE_OIL)).isEmpty();
    }

    @Test
    void is_immutable_even_if_the_source_list_changes() {
        List<ItemAmount> products = new ArrayList<>(List.of(new ItemAmount(PLASTIC, 2)));
        Recipe recipe = new Recipe(RecipeId.of("R"), "R", MachineId.of("M"), 6, List.of(), products, false, Set.of(), new PowerRange(30, 30), false);

        products.clear();

        assertThat(recipe.products()).hasSize(1);
    }

    @Test
    void allows_recipes_without_ingredients() {
        // Il en existe une dans le jeu (Converter)
        Recipe recipe = new Recipe(RecipeId.of("R"), "R", MachineId.of("M"), 6, List.of(),
                List.of(new ItemAmount(PLASTIC, 1)), false, Set.of(), new PowerRange(30, 30), false);

        assertThat(recipe.ingredientRates()).isEmpty();
    }

    @Test
    void rejects_a_recipe_without_products() {
        assertThatIllegalArgumentException().isThrownBy(() ->
                new Recipe(RecipeId.of("R"), "R", MachineId.of("M"), 6, List.of(), List.of(), false, Set.of(), new PowerRange(30, 30), false));
    }

    @Test
    void rejects_a_non_positive_quantity() {
        assertThatIllegalArgumentException().isThrownBy(() -> new ItemAmount(PLASTIC, 0));
    }

    @Test
    void rejects_blank_ids() {
        assertThatIllegalArgumentException().isThrownBy(() -> ItemId.of(" "));
    }
}
