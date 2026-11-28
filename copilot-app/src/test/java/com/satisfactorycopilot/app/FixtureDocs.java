package com.satisfactorycopilot.app;

import com.satisfactorycopilot.application.catalog.CatalogSource;
import com.satisfactorycopilot.app.catalog.GameDataProperties;
import com.satisfactorycopilot.app.catalog.StartupCatalogSource;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Fixture docs-sample.*.json du test-jar de copilot-gamedata (D-26), copiée sous les noms que l'application attend
 * ({@code en-US.json}, {@code fr.json}, D-24).
 */
public final class FixtureDocs {

    public static final String STRUCTURE = "en-US.json";
    public static final String FRENCH = "fr.json";

    private static CatalogSource shared;

    private FixtureDocs() {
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
                shared = new StartupCatalogSource(new GameDataProperties(dir.toString(), "fr"));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return shared;
    }

    private static void copy(String resource, Path target) {
        try (InputStream in = FixtureDocs.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalStateException("fixture absente du classpath : " + resource);
            }
            Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
