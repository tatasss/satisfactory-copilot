package com.satisfactorycopilot.application.catalog;

import com.satisfactorycopilot.application.FixtureCatalog;
import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.gamedata.MapMaxima;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DocsDirectoryCatalogSourceTest {

    @TempDir
    Path dir;

    @Test
    void loads_the_fixture_with_the_names_of_the_requested_language() {
        FixtureCatalog.copyTo(dir);

        var source = new DocsDirectoryCatalogSource(dir.toString(), "fr", MapMaxima.load(), FixtureCatalog.SETTINGS);

        assertThat(source.catalog().item(ItemId.of("Desc_Plastic_C")).orElseThrow().name()).isEqualTo("Plastique");
        assertThat(source.locale()).isEqualTo(Locale.FRENCH);
        assertThat(source.mapMaxima()).isNotEmpty();
    }

    @Test
    void an_empty_directory_setting_is_reported_with_the_adapter_own_setting_name() {
        assertThatThrownBy(() -> new DocsDirectoryCatalogSource("", "fr", MapMaxima.load(), FixtureCatalog.SETTINGS))
                .isInstanceOf(CatalogUnavailableException.class)
                .hasMessage("La variable test.docs-dir est vide : le dossier des fichiers du jeu n'est pas configuré.")
                .extracting(e -> ((CatalogUnavailableException) e).action()).isEqualTo("Corriger test.docs-dir.");
    }

    @Test
    void a_missing_language_file_names_the_language_setting() {
        FixtureCatalog.copyTo(dir);

        assertThatThrownBy(() -> new DocsDirectoryCatalogSource(dir.toString(), "de", MapMaxima.load(),
                FixtureCatalog.SETTINGS))
                .isInstanceOf(CatalogUnavailableException.class)
                .hasMessageContaining("de.json est introuvable (variable test.locale)")
                .extracting(e -> ((CatalogUnavailableException) e).action()).isEqualTo("Corriger test.locale.");
    }
}
