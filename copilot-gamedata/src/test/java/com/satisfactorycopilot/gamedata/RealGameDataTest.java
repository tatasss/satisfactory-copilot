package com.satisfactorycopilot.gamedata;

import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.Item;
import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.domain.MachineId;
import com.satisfactorycopilot.domain.PowerRange;
import com.satisfactorycopilot.domain.Progression;
import com.satisfactorycopilot.domain.Rate;
import com.satisfactorycopilot.domain.Recipe;
import com.satisfactorycopilot.domain.RecipeId;
import com.satisfactorycopilot.domain.Schematic;
import com.satisfactorycopilot.domain.SchematicId;
import com.satisfactorycopilot.domain.SchematicType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.nio.file.Path;
import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Charge les vraies données du jeu installé. Ignoré si la variable n'est pas définie, par ex. :
 * {@code SATISFACTORY_DOCS_DIR=D:\jeu\epic\jeu\satisfactory\Satisfactory\CommunityResources\Docs}
 * <p>
 * Ce test détecte les changements de format après un patch du jeu (ou le DLC).
 */
@EnabledIfEnvironmentVariable(named = "SATISFACTORY_DOCS_DIR", matches = ".+")
class RealGameDataTest {

    @Test
    void loads_the_whole_game() {
        Path docs = Path.of(System.getenv("SATISFACTORY_DOCS_DIR"));

        GameCatalog catalog = DocsCatalogLoader.load(docs.resolve("en-US.json"), docs.resolve("fr.json"));

        // Valeurs observées sur la version du 20/11/2026 : à ajuster après une mise à jour du jeu.
        assertThat(catalog.recipes()).hasSizeGreaterThanOrEqualTo(291);
        assertThat(catalog.recipes().stream().filter(Recipe::alternate).count()).isGreaterThanOrEqualTo(100);
        assertThat(catalog.machines()).hasSizeGreaterThanOrEqualTo(11);
        assertThat(catalog.recipesProducing(ItemId.of("Desc_Computer_C"))).isNotEmpty();

        // Étape 2, T2 : ressources brutes (FGResourceDescriptor) et sinkable (S2-2), relevés du 21/11/2026.
        assertThat(catalog.rawResources()).extracting(i -> i.id().value()).containsExactlyInAnyOrder(
                "Desc_LiquidOil_C", "Desc_Water_C", "Desc_NitrogenGas_C", "Desc_OreIron_C", "Desc_Coal_C",
                "Desc_OreCopper_C", "Desc_Stone_C", "Desc_RawQuartz_C", "Desc_SAM_C", "Desc_OreBauxite_C",
                "Desc_OreGold_C", "Desc_Sulfur_C", "Desc_OreUranium_C");
        assertThat(catalog.items()).filteredOn(i -> i.form().isFluid()).noneMatch(Item::sinkable);
        assertThat(Stream.of("Desc_OreUranium_C", "Desc_NuclearFuelRod_C", "Desc_PlutoniumFuelRod_C", "Desc_Plastic_C"))
                .allMatch(id -> catalog.item(ItemId.of(id)).orElseThrow().sinkable());
        assertThat(Stream.of("Desc_NuclearWaste_C", "Desc_PlutoniumWaste_C", "Desc_Ficsonium_C", "Desc_Crystal_C"))
                .noneMatch(id -> catalog.item(ItemId.of(id)).orElseThrow().sinkable());

        // Étape 2, T3 : schematics et déblocages, relevés du 21/11/2026 (à ajuster après une mise à jour du jeu).
        assertThat(catalog.schematics()).hasSize(574);
        assertThat(catalog.recipes()).filteredOn(r -> !r.synthetic()).hasSize(291);
        assertThat(catalog.recipes()).allMatch(r -> !r.unlockedBy().isEmpty());
        assertThat(catalog.recipes().stream().filter(Recipe::alternate).count()).isEqualTo(109);
        assertThat(catalog.schematics().stream().filter(Schematic::event).count()).isEqualTo(17);
        assertThat(catalog.recipes().stream().filter(r -> r.unlockedBy().stream()
                .allMatch(id -> catalog.schematic(id).orElseThrow().event())).count()).isEqualTo(15);
        assertThat(catalog.schematic(SchematicId.of("Schematic_5-1_C"))).hasValueSatisfying(s -> {
            assertThat(s.type()).isEqualTo(SchematicType.MILESTONE);
            assertThat(s.tier()).isEqualTo(5);
            assertThat(s.unlockedRecipes()).contains(RecipeId.of("Recipe_Plastic_C"));
        });

        // Étape 2, T4 : puissance par recette (D-10), relevés du 21/11/2026.
        Set<String> variable = Set.of("Build_HadronCollider_C", "Build_Converter_C", "Build_QuantumEncoder_C");
        assertThat(catalog.recipes()).filteredOn(r -> variable.contains(r.machine().value())).hasSize(43)
                .allMatch(r -> r.power().maxMW() > r.power().minMW());
        assertThat(catalog.recipe(RecipeId.of("Recipe_Coal_Iron_C"))).map(Recipe::power).hasValue(new PowerRange(100, 400));
        assertThat(Stream.of("Recipe_SpaceElevatorPart_10_C", "Recipe_SpaceElevatorPart_11_C")).allSatisfy(id -> {
            Recipe anomaly = catalog.recipe(RecipeId.of(id)).orElseThrow();
            double machinePower = catalog.machine(anomaly.machine()).orElseThrow().powerMW();
            assertThat(anomaly.power()).isEqualTo(new PowerRange(machinePower, machinePower));
        });
        assertThat(variable).allSatisfy(id -> assertThat(catalog.machine(MachineId.of(id)).orElseThrow().powerMW()).isZero());

        // Tableau de bord des usines (D-124) : bâtiments sans recette, chargés pour leur nom et leur puissance.
        assertThat(catalog.machine(MachineId.of("Build_MinerMk1_C"))).map(m -> m.powerMW()).hasValue(5.0);
        assertThat(catalog.machine(MachineId.of("Build_MinerMk2_C"))).map(m -> m.powerMW()).hasValue(15.0);
        assertThat(catalog.machine(MachineId.of("Build_MinerMk3_C"))).map(m -> m.powerMW()).hasValue(45.0);
        assertThat(catalog.machine(MachineId.of("Build_GeneratorCoal_C"))).map(m -> m.powerMW()).hasValue(0.0);
        assertThat(catalog.machine(MachineId.of("Build_PipelinePump_C"))).map(m -> m.powerMW()).hasValue(4.0);

        // Étape 2, T5 : recette synthétique de l'eau (D-09, E-17 à E-20).
        assertThat(catalog.machine(MachineId.of("Build_WaterPump_C"))).map(m -> m.powerMW()).hasValue(20.0);
        assertThat(catalog.recipe(RecipeId.of("Synthetic_WaterExtraction_C"))).hasValueSatisfying(water -> {
            assertThat(water.synthetic()).isTrue();
            assertThat(water.productRateOf(ItemId.of("Desc_Water_C")))
                    .hasValueSatisfying(rate -> assertThat(rate.isCloseTo(Rate.perMinute(120))).isTrue());
            assertThat(water.unlockedBy()).containsExactly(SchematicId.of("Schematic_3-1_C"));
            assertThat(water.power()).isEqualTo(new PowerRange(20, 20));
        });
        assertThat(catalog.recipes()).filteredOn(Recipe::synthetic).hasSize(1);
        assertThat(catalog.freeSources()).hasSize(12).extracting(i -> i.id().value()).doesNotContain("Desc_Water_C");

        // Étape 2, T3b : schematics accordés par d'autres schematics.
        assertThat(catalog.schematics().stream().mapToInt(s -> s.grantedSchematics().size()).sum()).isEqualTo(130);
        assertThat(catalog.schematic(SchematicId.of("Schematic_9-1_C"))).map(Schematic::grantedSchematics)
                .hasValueSatisfying(granted -> assertThat(granted).contains(SchematicId.of("Schematic_9-1-1_C")));
        assertThat(catalog.schematic(SchematicId.of("Schematic_9-1-1_C"))).hasValueSatisfying(converter -> {
            assertThat(converter.type()).isEqualTo(SchematicType.CUSTOM);
            assertThat(converter.unlockedRecipes()).hasSize(19)
                    .allMatch(id -> catalog.recipe(id).orElseThrow().machine().value().equals("Build_Converter_C"));
        });

        // Étape 3, T1a : progression (P-01 à P-03), relevés du 21/11/2026.
        assertThat(catalog.startingSchematics()).extracting(s -> s.id().value()).containsExactly("Schematic_StartingRecipes_C");
        assertThat(Stream.of(0, 2, 5, 9).map(n -> catalog.availableRecipes(Progression.upToTier(catalog, n)).stream()
                .filter(r -> !r.synthetic()).count())).containsExactly(11L, 16L, 46L, 128L);
        RecipeId water = RecipeId.of("Synthetic_WaterExtraction_C");
        assertThat(catalog.availableRecipes(Progression.upToTier(catalog, 2))).extracting(Recipe::id).doesNotContain(water);
        assertThat(catalog.availableRecipes(Progression.upToTier(catalog, 3))).extracting(Recipe::id).contains(water);

        // Étape 3, T1b (M-02) : un maximum de la carte pour chaque source libre, ni plus ni moins (R-07).
        assertThat(MapMaxima.load().keySet()).containsExactlyInAnyOrderElementsOf(
                catalog.freeSources().stream().map(Item::id).toList());
    }
}
