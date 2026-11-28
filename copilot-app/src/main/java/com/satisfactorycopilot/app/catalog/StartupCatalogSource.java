package com.satisfactorycopilot.app.catalog;

import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.Item;
import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.domain.Rate;
import com.satisfactorycopilot.gamedata.DocsCatalogLoader;
import com.satisfactorycopilot.gamedata.GameDataFormatException;
import com.satisfactorycopilot.gamedata.MapMaxima;

import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.List;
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

    /** Dans l'image Docker, l'application tourne sous l'UID 10001 et lit un volume monté en lecture seule (D-55). */
    private static final String READ_ACTION = "Donner les droits de lecture sur ce dossier et ses fichiers"
            + " à l'utilisateur de l'application (UID 10001 dans l'image Docker), par exemple avec chmod -R a+rX.";

    private final GameCatalog catalog;
    private final Map<ItemId, Rate> mapMaxima;
    private final Locale locale;

    public StartupCatalogSource(GameDataProperties properties) {
        this(properties, MapMaxima.load());
    }

    /** @param mapMaxima table des maxima ; les tests y passent une table incomplète */
    StartupCatalogSource(GameDataProperties properties, Map<ItemId, Rate> mapMaxima) {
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
        requireMapMaxima(catalog, mapMaxima);
        this.mapMaxima = mapMaxima;
        this.locale = Locale.forLanguageTag(properties.locale());
    }

    /**
     * Le solveur exige un maximum de la carte pour chaque source libre (poids de rareté). Une source nouvelle après un
     * patch du jeu ferait échouer chaque plan en 500 : on l'arrête au démarrage (revue Dylan Dog ; RealGameDataTest
     * R-07 ne tourne qu'avec les vraies données).
     */
    private static void requireMapMaxima(GameCatalog catalog, Map<ItemId, Rate> mapMaxima) {
        List<String> missing = catalog.freeSources().stream()
                .map(Item::id)
                .filter(id -> !mapMaxima.containsKey(id))
                .map(ItemId::value)
                .toList();
        if (!missing.isEmpty()) {
            throw new CatalogUnavailableException(
                    "Les sources libres " + missing + " du jeu n'ont pas de maximum de la carte dans map-maxima.json.",
                    "Ajouter leur maximum à copilot-gamedata/src/main/resources/map-maxima.json (relevé du wiki,"
                            + " toutes les ressources à 250 %), puis lancer RealGameDataTest.");
        }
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
        if (!Files.isReadable(dir) || !Files.isExecutable(dir)) {
            throw new CatalogUnavailableException(
                    "Le dossier " + dir.toAbsolutePath() + " (propriété " + GameDataProperties.DOCS_DIR
                            + ") n'est pas lisible par l'utilisateur de l'application.",
                    READ_ACTION);
        }
        return dir;
    }

    private static Path requireFile(Path file, String property, String action) {
        if (!Files.isRegularFile(file)) {
            throw new CatalogUnavailableException(
                    "Le fichier " + file.toAbsolutePath() + " est introuvable (propriété " + property + ").",
                    action);
        }
        if (!Files.isReadable(file)) {
            throw new CatalogUnavailableException(
                    "Le fichier " + file.toAbsolutePath() + " n'est pas lisible par l'utilisateur de l'application.",
                    READ_ACTION);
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
