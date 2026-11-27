package com.satisfactorycopilot.app.catalog;

import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.domain.Rate;
import com.satisfactorycopilot.gamedata.DocsCatalogLoader;
import com.satisfactorycopilot.gamedata.GameDataFormatException;
import com.satisfactorycopilot.gamedata.MapMaxima;

import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;

/**
 * Implémentation v1 de {@link CatalogSource} : charge une seule fois, à la construction, {@code <docs-dir>/en-US.json}
 * et {@code <docs-dir>/<locale>.json} (noms fixes, D-24). Tout problème fait échouer le démarrage : pas de repli
 * silencieux vers l'anglais.
 */
public final class StartupCatalogSource implements CatalogSource {

    /** Fichier de structure du jeu, toujours lu : il porte les recettes ; les noms localisés viennent en surcharge. */
    static final String STRUCTURE_FILE = "en-US.json";

    private static final String DOCS_ACTION = "Faire pointer " + GameDataProperties.DOCS_DIR
            + " (ou la variable d'environnement SATISFACTORY_DOCS_DIR) sur le dossier CommunityResources/Docs"
            + " de l'installation du jeu, qui contient en-US.json.";

    private final GameCatalog catalog;
    private final Map<ItemId, Rate> mapMaxima;
    private final Locale locale;

    public StartupCatalogSource(GameDataProperties properties) {
        Path docsDir = docsDir(properties.docsDir());
        Path structure = requireFile(docsDir.resolve(STRUCTURE_FILE), GameDataProperties.DOCS_DIR, DOCS_ACTION);
        Path localized = requireFile(docsDir.resolve(properties.locale() + ".json"), GameDataProperties.LOCALE,
                "Choisir dans " + GameDataProperties.LOCALE + " une langue dont le fichier existe dans ce dossier"
                        + " (par exemple fr pour fr.json, en-US pour en-US.json).");
        try {
            this.catalog = DocsCatalogLoader.load(structure, localized);
        } catch (GameDataFormatException e) {
            throw new CatalogUnavailableException(
                    "Les fichiers du jeu dans " + docsDir.toAbsolutePath() + " ont un format inattendu : "
                            + e.getMessage(),
                    "Vérifier que " + GameDataProperties.DOCS_DIR + " pointe sur les fichiers d'une version du jeu"
                            + " prise en charge ; après une mise à jour du jeu, lancer RealGameDataTest.",
                    e);
        }
        this.mapMaxima = MapMaxima.load();
        this.locale = Locale.forLanguageTag(properties.locale());
    }

    private static Path docsDir(String value) {
        if (value == null || value.isBlank()) {
            throw new CatalogUnavailableException(
                    "La propriété " + GameDataProperties.DOCS_DIR + " est vide : le dossier des fichiers du jeu"
                            + " n'est pas configuré.",
                    DOCS_ACTION);
        }
        Path dir;
        try {
            dir = Path.of(value);
        } catch (InvalidPathException e) {
            throw new CatalogUnavailableException(
                    "La propriété " + GameDataProperties.DOCS_DIR + " n'est pas un chemin valide : " + value,
                    DOCS_ACTION, e);
        }
        if (!Files.isDirectory(dir)) {
            throw new CatalogUnavailableException(
                    "Le dossier " + dir.toAbsolutePath() + " (propriété " + GameDataProperties.DOCS_DIR
                            + ") n'existe pas ou n'est pas un dossier.",
                    DOCS_ACTION);
        }
        return dir;
    }

    private static Path requireFile(Path file, String property, String action) {
        if (!Files.isRegularFile(file)) {
            throw new CatalogUnavailableException(
                    "Le fichier " + file.toAbsolutePath() + " est introuvable (propriété " + property + ").",
                    action);
        }
        return file;
    }

    @Override
    public GameCatalog catalog() {
        return catalog;
    }

    @Override
    public Map<ItemId, Rate> mapMaxima() {
        return mapMaxima;
    }

    @Override
    public Locale locale() {
        return locale;
    }
}
