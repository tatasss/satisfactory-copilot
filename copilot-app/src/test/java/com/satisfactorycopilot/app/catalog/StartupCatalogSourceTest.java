package com.satisfactorycopilot.app.catalog;

import com.satisfactorycopilot.app.FixtureDocs;
import com.satisfactorycopilot.application.catalog.CatalogSource;
import com.satisfactorycopilot.application.catalog.CatalogUnavailableException;
import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.gamedata.GameDataFormatException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.diagnostics.FailureAnalysis;
import org.springframework.boot.diagnostics.FailureAnalyzer;
import org.springframework.boot.test.context.assertj.AssertableApplicationContext;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.ContextConsumer;
import org.springframework.core.io.support.SpringFactoriesLoader;

import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class StartupCatalogSourceTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(CatalogConfiguration.class);

    @TempDir
    Path dir;

    @Test
    void loads_the_fixture_with_french_names_and_the_map_maxima() {
        FixtureDocs.copyTo(dir);

        runner.withPropertyValues(GameDataProperties.DOCS_DIR + "=" + dir).run(context -> {
            CatalogSource source = context.getBean(CatalogSource.class);
            assertThat(source.catalog().item(ItemId.of("Desc_Plastic_C")).orElseThrow().name())
                    .isEqualTo("Plastique");
            assertThat(source.mapMaxima()).isNotEmpty();
            assertThat(source.locale()).isEqualTo(Locale.FRENCH);
        });
    }

    @Test
    void locale_defaults_to_french() {
        FixtureDocs.copyTo(dir);

        runner.withPropertyValues(GameDataProperties.DOCS_DIR + "=" + dir).run(context ->
                assertThat(context.getBean(GameDataProperties.class).locale()).isEqualTo("fr"));
    }

    @Test
    void reads_the_file_of_the_configured_locale() throws IOException {
        FixtureDocs.copyTo(dir);
        Files.delete(dir.resolve(FixtureDocs.FRENCH));

        runner.withPropertyValues(GameDataProperties.DOCS_DIR + "=" + dir, GameDataProperties.LOCALE + "=en-US")
                .run(context -> assertThat(context.getBean(CatalogSource.class).catalog()
                        .item(ItemId.of("Desc_Plastic_C")).orElseThrow().name()).isEqualTo("Plastic"));
    }

    @Test
    void empty_docs_dir_fails_startup_with_the_property_and_the_fix() {
        runner.withPropertyValues(GameDataProperties.DOCS_DIR + "=").run(failsWith(analysis -> {
            assertThat(analysis.getDescription()).contains("copilot.game-data.docs-dir").contains("vide");
            assertThat(analysis.getAction()).contains("SATISFACTORY_DOCS_DIR").contains("CommunityResources/Docs");
        }));
    }

    @Test
    void unset_docs_dir_fails_startup_like_an_empty_one() {
        runner.run(failsWith(analysis ->
                assertThat(analysis.getDescription()).contains("copilot.game-data.docs-dir").contains("vide")));
    }

    @Test
    void an_unreadable_docs_dir_fails_startup_saying_so_instead_of_missing_files() throws IOException {
        // Dans l'image, l'application tourne sous l'UID 10001 (D-55) : un dossier copié en 700 sur le serveur existe
        // mais ne se lit pas, et « introuvable » y enverrait chercher une faute de chemin.
        assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"), "droits POSIX requis");
        FixtureDocs.copyTo(dir);
        Files.setPosixFilePermissions(dir, PosixFilePermissions.fromString("---------"));
        try {
            assumeTrue(!Files.isReadable(dir), "lancé en root : les droits ne s'appliquent pas");

            runner.withPropertyValues(GameDataProperties.DOCS_DIR + "=" + dir).run(failsWith(analysis -> {
                assertThat(analysis.getDescription()).contains(dir.toAbsolutePath().toString())
                        .contains("n'est pas lisible").doesNotContain("introuvable");
                assertThat(analysis.getAction()).contains("lecture");
            }));
        } finally {
            Files.setPosixFilePermissions(dir, PosixFilePermissions.fromString("rwx------"));
        }
    }

    @Test
    void a_docs_dir_readable_but_not_traversable_fails_startup_saying_so() throws IOException {
        // Cas classique d'un « chmod -R a+r » sans X : le dossier se liste, mais ses fichiers ne s'ouvrent pas.
        assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"), "droits POSIX requis");
        FixtureDocs.copyTo(dir);
        Files.setPosixFilePermissions(dir, PosixFilePermissions.fromString("r--r--r--"));
        try {
            assumeTrue(!Files.isExecutable(dir), "lancé en root : les droits ne s'appliquent pas");

            runner.withPropertyValues(GameDataProperties.DOCS_DIR + "=" + dir).run(failsWith(analysis ->
                    assertThat(analysis.getDescription()).contains("n'est pas lisible").doesNotContain("introuvable")));
        } finally {
            Files.setPosixFilePermissions(dir, PosixFilePermissions.fromString("rwx------"));
        }
    }

    @Test
    void an_unreadable_game_file_fails_startup_saying_so_instead_of_missing() throws IOException {
        assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"), "droits POSIX requis");
        FixtureDocs.copyTo(dir);
        Path structure = dir.resolve(FixtureDocs.STRUCTURE);
        Files.setPosixFilePermissions(structure, PosixFilePermissions.fromString("---------"));
        assumeTrue(!Files.isReadable(structure), "lancé en root : les droits ne s'appliquent pas");

        runner.withPropertyValues(GameDataProperties.DOCS_DIR + "=" + dir).run(failsWith(analysis -> {
            assertThat(analysis.getDescription()).contains(structure.toAbsolutePath().toString())
                    .contains("n'est pas lisible").doesNotContain("introuvable");
            assertThat(analysis.getAction()).contains("lecture");
        }));
    }

    @Test
    void missing_docs_dir_fails_startup_with_its_path() {
        Path missing = dir.resolve("absent");

        runner.withPropertyValues(GameDataProperties.DOCS_DIR + "=" + missing).run(failsWith(analysis -> {
            assertThat(analysis.getDescription()).contains(missing.toAbsolutePath().toString())
                    .contains("n'existe pas");
            assertThat(analysis.getAction()).contains("copilot.game-data.docs-dir");
        }));
    }

    @Test
    void missing_structure_file_fails_startup_with_its_path() throws IOException {
        FixtureDocs.copyTo(dir);
        Files.delete(dir.resolve(FixtureDocs.STRUCTURE));

        runner.withPropertyValues(GameDataProperties.DOCS_DIR + "=" + dir).run(failsWith(analysis -> {
            assertThat(analysis.getDescription())
                    .contains(dir.resolve("en-US.json").toAbsolutePath().toString()).contains("introuvable");
            assertThat(analysis.getAction()).contains("CommunityResources/Docs");
        }));
    }

    @Test
    void missing_localized_file_fails_startup_without_falling_back_to_english() throws IOException {
        FixtureDocs.copyTo(dir);
        Files.delete(dir.resolve(FixtureDocs.FRENCH));

        runner.withPropertyValues(GameDataProperties.DOCS_DIR + "=" + dir).run(failsWith(analysis -> {
            assertThat(analysis.getDescription())
                    .contains(dir.resolve("fr.json").toAbsolutePath().toString())
                    .contains("copilot.game-data.locale");
            assertThat(analysis.getAction()).contains("copilot.game-data.locale");
        }));
    }

    @Test
    void invalid_file_format_fails_startup_citing_the_format_error() throws IOException {
        FixtureDocs.copyTo(dir);
        Files.writeString(dir.resolve(FixtureDocs.STRUCTURE), "[]");

        runner.withPropertyValues(GameDataProperties.DOCS_DIR + "=" + dir).run(failsWith(analysis -> {
            assertThat(analysis.getCause().getCause()).isInstanceOf(GameDataFormatException.class);
            assertThat(analysis.getDescription()).contains("format inattendu")
                    .contains(analysis.getCause().getCause().getMessage());
        }));
    }

    @Test
    void a_locale_that_is_not_a_language_tag_fails_startup() {
        FixtureDocs.copyTo(dir);

        runner.withPropertyValues(GameDataProperties.DOCS_DIR + "=" + dir, GameDataProperties.LOCALE + "=../x")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void a_free_source_without_map_maximum_fails_startup_instead_of_every_plan() {
        FixtureDocs.copyTo(dir);
        GameDataProperties properties = new GameDataProperties(dir.toString(), "fr");

        // Après un patch du jeu, une nouvelle source libre absente de map-maxima.json : chaque plan serait un 500.
        assertThatThrownBy(() -> new StartupCatalogSource(properties, Map.of()))
                .isInstanceOf(CatalogUnavailableException.class)
                .hasMessageContaining("Desc_LiquidOil_C").hasMessageContaining("map-maxima.json");
    }

    @Test
    void the_failure_analyzer_is_registered_with_spring_boot() {
        // Les analyseurs de Boot qui demandent des arguments de constructeur sont ignorés : seul le nôtre compte ici.
        assertThat(SpringFactoriesLoader.forDefaultResourceLocation()
                .load(FailureAnalyzer.class, (type, name, failure) -> { }))
                .hasAtLeastOneElementOfType(GameDataFailureAnalyzer.class);
    }

    private static ContextConsumer<AssertableApplicationContext> failsWith(Consumer<FailureAnalysis> check) {
        return context -> {
            assertThat(context).hasFailed();
            FailureAnalysis analysis = new GameDataFailureAnalyzer().analyze(context.getStartupFailure());
            assertThat(analysis).as("analyse de l'échec de démarrage").isNotNull();
            check.accept(analysis);
        };
    }
}
