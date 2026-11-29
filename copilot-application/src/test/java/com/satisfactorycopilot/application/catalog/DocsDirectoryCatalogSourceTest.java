package com.satisfactorycopilot.application.catalog;

import com.satisfactorycopilot.application.FixtureCatalog;
import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.gamedata.MapMaxima;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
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

    @Test
    void the_language_file_is_found_whatever_the_case_of_the_setting() {
        FixtureCatalog.copyTo(dir);

        for (String language : List.of("FR", "Fr")) {
            var source = new DocsDirectoryCatalogSource(dir.toString(), language, MapMaxima.load(),
                    FixtureCatalog.SETTINGS);

            assertThat(source.catalog().item(ItemId.of("Desc_Plastic_C")).orElseThrow().name()).isEqualTo("Plastique");
            assertThat(source.locale()).isEqualTo(Locale.FRENCH);
        }
    }

    @Test
    void the_exact_name_wins_then_a_single_name_equal_but_for_case() {
        assertThat(DocsDirectoryCatalogSource.languageFiles(List.of("en-US.json", "fr.json"), "en-us.json"))
                .containsExactly("en-US.json");
        assertThat(DocsDirectoryCatalogSource.languageFiles(List.of("fr.json", "FR.json"), "fr.json"))
                .containsExactly("fr.json");
        assertThat(DocsDirectoryCatalogSource.languageFiles(List.of("fr.json", "en-US.json"), "de.json")).isEmpty();
    }

    @Test
    void several_names_equal_but_for_case_are_all_returned_to_be_reported() {
        // Possible seulement sur un système de fichiers sensible à la casse (Linux).
        assertThat(DocsDirectoryCatalogSource.languageFiles(List.of("FR.json", "Fr.json", "x.json"), "fr.json"))
                .containsExactly("FR.json", "Fr.json");
    }
}
