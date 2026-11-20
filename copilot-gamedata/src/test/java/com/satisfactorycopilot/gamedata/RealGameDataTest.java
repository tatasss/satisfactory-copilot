package com.satisfactorycopilot.gamedata;

import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.domain.Recipe;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.nio.file.Path;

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
    }
}
