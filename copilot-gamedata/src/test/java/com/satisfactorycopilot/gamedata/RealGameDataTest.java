package com.satisfactorycopilot.gamedata;

import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.Item;
import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.domain.Recipe;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.nio.file.Path;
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
    }
}
