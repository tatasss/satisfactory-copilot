package com.satisfactorycopilot.application;

import com.satisfactorycopilot.application.catalog.CatalogSource;
import com.satisfactorycopilot.application.catalog.DocsDirectoryCatalogSource;
import com.satisfactorycopilot.gamedata.MapMaxima;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Fixture docs-sample.*.json du test-jar de copilot-gamedata (D-26), copiée sous les noms attendus
 * ({@code en-US.json}, {@code fr.json}, D-24).
 */
public final class FixtureCatalog {

    public static final String STRUCTURE = "en-US.json";
    public static final String FRENCH = "fr.json";

    /** Réglages fictifs : les messages d'échec citent ces noms. */
    public static final DocsDirectoryCatalogSource.Settings SETTINGS = new DocsDirectoryCatalogSource.Settings(
            "test.docs-dir", "variable test.docs-dir", "variable test.locale", "Corriger test.docs-dir.",
            "Corriger test.locale.");

    private static CatalogSource shared;

    private FixtureCatalog() {
    }

    /** Copie les deux fichiers de la fixture dans {@code dir}. */
    public static Path copyTo(Path dir) {
        copy("/docs-sample.en-US.json", dir.resolve(STRUCTURE));
        copy("/docs-sample.fr.json", dir.resolve(FRENCH));
        return dir;
    }

    /** Catalogue de la fixture, en français, chargé une fois pour tous les tests. */
    public static synchronized CatalogSource catalogSource() {
        if (shared == null) {
            try {
                Path dir = Files.createTempDirectory("copilot-docs");
                dir.toFile().deleteOnExit();
                copyTo(dir);
                dir.resolve(STRUCTURE).toFile().deleteOnExit();
                dir.resolve(FRENCH).toFile().deleteOnExit();
                shared = new DocsDirectoryCatalogSource(dir.toString(), "fr", MapMaxima.load(), SETTINGS);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return shared;
    }

    private static void copy(String resource, Path target) {
        try (InputStream in = FixtureCatalog.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalStateException("fixture absente du classpath : " + resource);
            }
            Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
