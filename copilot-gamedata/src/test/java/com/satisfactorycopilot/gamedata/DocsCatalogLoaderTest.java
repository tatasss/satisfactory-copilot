package com.satisfactorycopilot.gamedata;

import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.Item;
import com.satisfactorycopilot.domain.ItemAmount;
import com.satisfactorycopilot.domain.ItemForm;
import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.domain.Machine;
import com.satisfactorycopilot.domain.MachineId;
import com.satisfactorycopilot.domain.Recipe;
import com.satisfactorycopilot.domain.RecipeId;
import com.satisfactorycopilot.domain.SchematicId;
import com.satisfactorycopilot.domain.SchematicType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.net.URISyntaxException;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Teste le mapping sur un extrait réel des Docs.json (UTF-16, généré depuis le jeu) contenant :
 * Plastic, Recycled Plastic (alternative), Xeno-Zapper (établi uniquement),
 * Refinery, Constructor, Converter (puissance variable, sans recette dans l'extrait)
 * et un descriptor RF_INVALID (Desc_WorkBench_C).
 */
class DocsCatalogLoaderTest {

    static GameCatalog catalog;
    static GameCatalog frenchCatalog;

    @BeforeAll
    static void load() throws URISyntaxException {
        catalog = DocsCatalogLoader.load(resource("docs-sample.en-US.json"));
        frenchCatalog = DocsCatalogLoader.load(resource("docs-sample.en-US.json"), resource("docs-sample.fr.json"));
    }

    @Test
    void loads_extractor_generator_and_pump_buildings_as_machines_without_recipe() {
        assertThat(catalog.machine(MachineId.of("Build_MinerMk1_C"))).hasValueSatisfying(m -> {
            assertThat(m.name()).isEqualTo("Miner Mk.1");
            assertThat(m.powerMW()).isEqualTo(5.0);
        });
        assertThat(catalog.machine(MachineId.of("Build_GeneratorCoal_C"))).hasValueSatisfying(m -> {
            assertThat(m.name()).isEqualTo("Coal-Powered Generator");
            assertThat(m.powerMW()).isZero();
        });
        assertThat(catalog.machine(MachineId.of("Build_PipelinePump_C"))).hasValueSatisfying(m -> {
            assertThat(m.name()).isEqualTo("Pipeline Pump Mk.1");
            assertThat(m.powerMW()).isEqualTo(4.0);
        });
        assertThat(catalog.recipes()).noneMatch(r -> r.machine().value().equals("Build_MinerMk1_C")
                || r.machine().value().equals("Build_GeneratorCoal_C") || r.machine().value().equals("Build_PipelinePump_C"));
    }

    @Test
    void localizes_the_names_of_extractor_generator_and_pump_buildings() {
        assertThat(frenchCatalog.machine(MachineId.of("Build_MinerMk1_C")).orElseThrow().name()).isEqualTo("Foreuse Mk.1");
        assertThat(frenchCatalog.machine(MachineId.of("Build_GeneratorCoal_C")).orElseThrow().name()).isEqualTo("Générateur à charbon");
        assertThat(frenchCatalog.machine(MachineId.of("Build_PipelinePump_C")).orElseThrow().name()).isEqualTo("Pompe de pipeline Mk.1");
    }

    @Test
    void keeps_only_recipes_produced_by_a_machine() {
        assertThat(catalog.recipes()).filteredOn(r -> !r.synthetic()).extracting(Recipe::id).containsExactlyInAnyOrder(
                RecipeId.of("Recipe_Plastic_C"), RecipeId.of("Recipe_Alternate_Plastic_1_C"),
                RecipeId.of("Recipe_LiquidFuel_C"), RecipeId.of("Recipe_Alternate_ResidualFuel_C"));
    }

    @Test
    void reads_mam_research_and_keeps_only_its_machine_recipes() {
        assertThat(catalog.schematic(SchematicId.of("Research_Sulfur_LiquidFuel_C")).orElseThrow())
                .satisfies(s -> assertThat(s.type()).isEqualTo(SchematicType.MAM))
                .satisfies(s -> assertThat(s.unlockedRecipes()).containsExactly(RecipeId.of("Recipe_LiquidFuel_C")));
        // Le Xeno-Zapper se fabrique à l'établi : la recherche reste, sans recette.
        assertThat(catalog.schematic(SchematicId.of("Research_Caterium_XenoZapper_C")).orElseThrow().unlockedRecipes())
                .isEmpty();
        // Une recette « Alternate: … » débloquée par le seul MAM n'est pas alternative (pas de disque dur).
        assertThat(catalog.recipe(RecipeId.of("Recipe_Alternate_ResidualFuel_C")).orElseThrow().alternate())
                .isFalse();
    }

    @Test
    void maps_a_recipe_and_normalizes_fluids_to_cubic_meters() {
        Recipe plastic = catalog.recipe(RecipeId.of("Recipe_Plastic_C")).orElseThrow();

        assertThat(plastic.name()).isEqualTo("Plastic");
        assertThat(plastic.machine()).isEqualTo(MachineId.of("Build_OilRefinery_C"));
        assertThat(plastic.cycleSeconds()).isEqualTo(6.0);
        assertThat(plastic.ingredients()).containsExactly(ItemAmount.of("Desc_LiquidOil_C", 3.0));
        assertThat(plastic.products()).containsExactly(
                ItemAmount.of("Desc_Plastic_C", 2.0),
                ItemAmount.of("Desc_HeavyOilResidue_C", 1.0));
        assertThat(plastic.alternate()).isFalse();
    }

    @Test
    void detects_alternate_recipes_through_hard_drive_schematics() {
        assertThat(catalog.recipe(RecipeId.of("Recipe_Alternate_Plastic_1_C")))
                .hasValueSatisfying(r -> assertThat(r.alternate()).isTrue());
    }

    @Test
    void maps_items_with_their_form_and_sink_points() {
        assertThat(catalog.item(ItemId.of("Desc_Plastic_C"))).hasValueSatisfying(item -> {
            assertThat(item.form()).isEqualTo(ItemForm.SOLID);
            assertThat(item.sinkPoints()).isEqualTo(75);
        });
        assertThat(catalog.item(ItemId.of("Desc_LiquidOil_C"))).map(Item::form).hasValue(ItemForm.LIQUID);
    }

    @Test
    void ignores_descriptors_that_are_not_real_items() {
        assertThat(catalog.item(ItemId.of("Desc_WorkBench_C"))).isEmpty();
    }

    @Test
    void maps_machines_with_their_power_consumption() {
        assertThat(catalog.machine(MachineId.of("Build_OilRefinery_C")))
                .hasValueSatisfying(m -> {
                    assertThat(m.name()).isEqualTo("Refinery");
                    assertThat(m.powerMW()).isEqualTo(30.0);
                });
    }

    @Test
    void uses_localized_names_when_provided() {
        assertThat(frenchCatalog.item(ItemId.of("Desc_Plastic_C"))).map(Item::name).hasValue("Plastique");
        assertThat(frenchCatalog.recipe(RecipeId.of("Recipe_Alternate_Plastic_1_C")))
                .map(Recipe::name).hasValue("Plastique recyclé (alternative)");
        assertThat(frenchCatalog.machine(MachineId.of("Build_OilRefinery_C"))).map(Machine::name)
                .hasValueSatisfying(name -> assertThat(name).isNotBlank());
    }

    static Path resource(String name) throws URISyntaxException {
        return Path.of(DocsCatalogLoaderTest.class.getClassLoader().getResource(name).toURI());
    }
}
