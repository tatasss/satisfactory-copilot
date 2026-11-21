package com.satisfactorycopilot.domain;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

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
        GameCatalog catalog = new GameCatalog(ITEMS, List.of(REFINERY), List.of(RecipeTest.plastic()), List.of());

        assertThat(catalog.recipesProducing(PLASTIC)).extracting(Recipe::id)
                .containsExactly(RecipeId.of("Recipe_Plastic_C"));
        assertThat(catalog.recipesProducing(HEAVY_OIL_RESIDUE)).hasSize(1);
        assertThat(catalog.recipesProducing(CRUDE_OIL)).isEmpty();
    }

    @Test
    void lists_raw_resources_only() {
        // Le pétrole est produit par aucune recette ici, mais c'est l'attribut qui compte (D-09), pas le graphe.
        GameCatalog catalog = new GameCatalog(ITEMS, List.of(REFINERY), List.of(RecipeTest.plastic()), List.of());

        assertThat(catalog.rawResources()).extracting(Item::id).containsExactly(CRUDE_OIL);
    }

    @Test
    void excludes_raw_resources_produced_by_a_synthetic_recipe_from_free_sources() {
        // Note de revue T2 : l'eau est une ressource brute, mais une recette synthétique (l'extracteur) la produit ;
        // la donner aussi comme source libre ferait disparaître l'extracteur du plan (D-09).
        Item water = new Item(ItemId.of("Desc_Water_C"), "Water", ItemForm.LIQUID, 5, true, false);
        Recipe extraction = new Recipe(RecipeId.of("Synthetic_WaterExtraction_C"), "Water", REFINERY.id(), 1, List.of(),
                List.of(new ItemAmount(water.id(), 2)), false, Set.of(), new PowerRange(20, 20), true);
        List<Item> items = new ArrayList<>(ITEMS);
        items.add(water);

        GameCatalog catalog = new GameCatalog(items, List.of(REFINERY), List.of(RecipeTest.plastic(), extraction), List.of());

        assertThat(catalog.rawResources()).extracting(Item::id).containsExactly(CRUDE_OIL, water.id());
        assertThat(catalog.freeSources()).extracting(Item::id).containsExactly(CRUDE_OIL);
    }

    @Test
    void resolves_references_by_id() {
        GameCatalog catalog = new GameCatalog(ITEMS, List.of(REFINERY), List.of(RecipeTest.plastic()), List.of());

        assertThat(catalog.item(PLASTIC)).map(Item::sinkPoints).hasValue(75);
        assertThat(catalog.machine(REFINERY.id())).hasValue(REFINERY);
        assertThat(catalog.item(ItemId.of("Desc_Unknown_C"))).isEmpty();
    }

    @Test
    void refuses_a_recipe_referencing_an_unknown_item() {
        List<Item> withoutResidue = ITEMS.subList(0, 2);

        assertThatIllegalArgumentException()
                .isThrownBy(() -> new GameCatalog(withoutResidue, List.of(REFINERY), List.of(RecipeTest.plastic()), List.of()))
                .withMessageContaining("unknown item Desc_HeavyOilResidue_C");
    }

    @Test
    void refuses_a_recipe_referencing_an_unknown_machine() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new GameCatalog(ITEMS, List.of(), List.of(RecipeTest.plastic()), List.of()))
                .withMessageContaining("unknown machine Build_OilRefinery_C");
    }

    @Test
    void refuses_duplicate_ids() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new GameCatalog(ITEMS, List.of(REFINERY, REFINERY), List.of(), List.of()))
                .withMessageContaining("Duplicate machine");
    }

    // --- Provenance des recettes (étape 2, T3) : cohérente dans les deux sens ---

    static final SchematicId HARD_DRIVE = SchematicId.of("Schematic_Alt_C");
    static final SchematicId MILESTONE = SchematicId.of("Schematic_5-1_C");
    static final RecipeId PLASTIC_RECIPE = RecipeId.of("Recipe_Plastic_C");

    static Recipe plasticUnlockedBy(boolean alternate, SchematicId... unlockedBy) {
        Recipe p = RecipeTest.plastic();
        return new Recipe(p.id(), p.name(), p.machine(), p.cycleSeconds(), p.ingredients(), p.products(),
                alternate, Set.of(unlockedBy), p.power(), false);
    }

    static Schematic schematic(SchematicId id, SchematicType type, RecipeId... unlocks) {
        return new Schematic(id, id.value(), type, 1, Set.of(unlocks), Set.of(), false, false);
    }

    @Test
    void accepts_a_consistent_provenance() {
        GameCatalog catalog = new GameCatalog(ITEMS, List.of(REFINERY), List.of(plasticUnlockedBy(true, HARD_DRIVE, MILESTONE)),
                List.of(schematic(HARD_DRIVE, SchematicType.ALTERNATE, PLASTIC_RECIPE), schematic(MILESTONE, SchematicType.MILESTONE, PLASTIC_RECIPE)));

        assertThat(catalog.schematic(HARD_DRIVE)).map(Schematic::type).hasValue(SchematicType.ALTERNATE);
    }

    static Stream<Arguments> inconsistent_provenances() {
        return Stream.of(
                Arguments.of("unknown schematic", plasticUnlockedBy(false, MILESTONE), List.of(), "unknown schematic"),
                Arguments.of("schematic does not list the recipe", plasticUnlockedBy(false, MILESTONE),
                        List.of(schematic(MILESTONE, SchematicType.MILESTONE)), "does not unlock"),
                Arguments.of("recipe does not list the schematic", plasticUnlockedBy(false),
                        List.of(schematic(MILESTONE, SchematicType.MILESTONE, PLASTIC_RECIPE)), "unlockedBy"),
                Arguments.of("schematic unlocks an unknown recipe", plasticUnlockedBy(false),
                        List.of(schematic(MILESTONE, SchematicType.MILESTONE, RecipeId.of("Recipe_Ghost_C"))), "unknown recipe"),
                Arguments.of("alternate without hard drive", plasticUnlockedBy(true, MILESTONE),
                        List.of(schematic(MILESTONE, SchematicType.MILESTONE, PLASTIC_RECIPE)), "alternate"),
                Arguments.of("hard drive but not alternate", plasticUnlockedBy(false, HARD_DRIVE),
                        List.of(schematic(HARD_DRIVE, SchematicType.ALTERNATE, PLASTIC_RECIPE)), "alternate"),
                Arguments.of("grants an unknown schematic", plasticUnlockedBy(false, MILESTONE),
                        List.of(new Schematic(MILESTONE, "M", SchematicType.MILESTONE, 5, Set.of(PLASTIC_RECIPE),
                                Set.of(SchematicId.of("Schematic_Ghost_C")), false, false)), "grants unknown schematic"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("inconsistent_provenances")
    void refuses_an_inconsistent_provenance(String label, Recipe recipe, List<Schematic> schematics, String expected) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new GameCatalog(ITEMS, List.of(REFINERY), List.of(recipe), schematics))
                .withMessageContaining(expected);
    }

    @Test
    void exposes_read_only_collections() {
        GameCatalog catalog = new GameCatalog(ITEMS, List.of(REFINERY), List.of(RecipeTest.plastic()), List.of());

        assertThat(catalog.items()).hasSize(3);
        assertThatThrownBy(() -> catalog.items().clear())
                .isInstanceOf(UnsupportedOperationException.class);
    }
}
