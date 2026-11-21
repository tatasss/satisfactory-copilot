package com.satisfactorycopilot.domain;

import org.junit.jupiter.api.Test;

import java.util.List;

import static com.satisfactorycopilot.domain.RecipeTest.CRUDE_OIL;
import static com.satisfactorycopilot.domain.RecipeTest.HEAVY_OIL_RESIDUE;
import static com.satisfactorycopilot.domain.RecipeTest.PLASTIC;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GameCatalogTest {

    static final Machine REFINERY = new Machine(MachineId.of("Build_OilRefinery_C"), "Refinery", 30);

    static final List<Item> ITEMS = List.of(
            new Item(CRUDE_OIL, "Crude Oil", ItemForm.LIQUID, 0, true, false),
            new Item(PLASTIC, "Plastic", ItemForm.SOLID, 75, false, true),
            new Item(HEAVY_OIL_RESIDUE, "Heavy Oil Residue", ItemForm.LIQUID, 0, false, false));

    @Test
    void indexes_recipes_by_every_item_they_produce() {
        GameCatalog catalog = new GameCatalog(ITEMS, List.of(REFINERY), List.of(RecipeTest.plastic()));

        assertThat(catalog.recipesProducing(PLASTIC)).extracting(Recipe::id)
                .containsExactly(RecipeId.of("Recipe_Plastic_C"));
        assertThat(catalog.recipesProducing(HEAVY_OIL_RESIDUE)).hasSize(1);
        assertThat(catalog.recipesProducing(CRUDE_OIL)).isEmpty();
    }

    @Test
    void lists_raw_resources_only() {
        // Le pétrole est produit par aucune recette ici, mais c'est l'attribut qui compte (D-09), pas le graphe.
        GameCatalog catalog = new GameCatalog(ITEMS, List.of(REFINERY), List.of(RecipeTest.plastic()));

        assertThat(catalog.rawResources()).extracting(Item::id).containsExactly(CRUDE_OIL);
    }

    @Test
    void resolves_references_by_id() {
        GameCatalog catalog = new GameCatalog(ITEMS, List.of(REFINERY), List.of(RecipeTest.plastic()));

        assertThat(catalog.item(PLASTIC)).map(Item::sinkPoints).hasValue(75);
        assertThat(catalog.machine(REFINERY.id())).hasValue(REFINERY);
        assertThat(catalog.item(ItemId.of("Desc_Unknown_C"))).isEmpty();
    }

    @Test
    void refuses_a_recipe_referencing_an_unknown_item() {
        List<Item> withoutResidue = ITEMS.subList(0, 2);

        assertThatIllegalArgumentException()
                .isThrownBy(() -> new GameCatalog(withoutResidue, List.of(REFINERY), List.of(RecipeTest.plastic())))
                .withMessageContaining("unknown item Desc_HeavyOilResidue_C");
    }

    @Test
    void refuses_a_recipe_referencing_an_unknown_machine() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new GameCatalog(ITEMS, List.of(), List.of(RecipeTest.plastic())))
                .withMessageContaining("unknown machine Build_OilRefinery_C");
    }

    @Test
    void refuses_duplicate_ids() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new GameCatalog(ITEMS, List.of(REFINERY, REFINERY), List.of()))
                .withMessageContaining("Duplicate machine");
    }

    @Test
    void exposes_read_only_collections() {
        GameCatalog catalog = new GameCatalog(ITEMS, List.of(REFINERY), List.of(RecipeTest.plastic()));

        assertThat(catalog.items()).hasSize(3);
        assertThatThrownBy(() -> catalog.items().clear())
                .isInstanceOf(UnsupportedOperationException.class);
    }
}
