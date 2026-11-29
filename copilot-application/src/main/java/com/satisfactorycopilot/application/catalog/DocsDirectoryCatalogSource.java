package com.satisfactorycopilot.application.catalog;

import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.Item;
import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.domain.Rate;
import com.satisfactorycopilot.gamedata.DocsCatalogLoader;
import com.satisfactorycopilot.gamedata.GameDataFormatException;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

/**
 * {@link CatalogSource} chargé une seule fois, à la construction, depuis {@code <dossier>/en-US.json} et
 * {@code <dossier>/<langue>.json} (D-24 ; tous deux trouvés sans tenir compte de la casse, D-113). Tout problème lève une {@link CatalogUnavailableException} en
 * français : pas de repli silencieux vers l'anglais. Partagé par les adaptateurs entrants (D-64), qui nomment chacun
 * leur réglage dans les messages ({@link Settings}).
 */
public final class DocsDirectoryCatalogSource implements CatalogSource {

    /** Fichier de structure du jeu, toujours lu : il porte les recettes ; les noms localisés viennent en surcharge. */
    public static final String STRUCTURE_FILE = "en-US.json";

    /** Dans l'image Docker, l'application tourne sous l'UID 10001 et lit un volume monté en lecture seule (D-55). */
    private static final String READ_ACTION = "Donner les droits de lecture sur ce dossier et ses fichiers"
            + " à l'utilisateur de l'application (UID 10001 dans l'image Docker), par exemple avec chmod -R a+rX.";

    /**
     * Désignation des réglages dans les messages, propre à chaque adaptateur.
     *
     * @param docsDirName  le nom seul du réglage du dossier ({@code copilot.game-data.docs-dir})
     * @param docsDir      le même réglage précédé de son genre, féminin car les messages disent « La … » (« propriété copilot.game-data.docs-dir »,
     *                     « variable d'environnement SATISFACTORY_DOCS_DIR »)
     * @param locale       le réglage de la langue, sous la même forme que {@code docsDir}
     * @param docsAction   correction proposée quand le dossier manque ou est invalide
     * @param localeAction correction proposée quand le fichier de la langue manque
     */
    public record Settings(String docsDirName, String docsDir, String locale, String docsAction, String localeAction) {
    }

    private final GameCatalog catalog;
    private final Map<ItemId, Rate> mapMaxima;
    private final Locale locale;

    /**
     * @param docsDir   dossier {@code CommunityResources/Docs} ; vide ou {@code null} : non configuré
     * @param language  langue des noms, qui est aussi le nom du fichier localisé ({@code fr} → {@code fr.json})
     * @param mapMaxima table des maxima de la carte ; les tests y passent une table incomplète
     */
    public DocsDirectoryCatalogSource(String docsDir, String language, Map<ItemId, Rate> mapMaxima,
                                      Settings settings) {
        Path dir = docsDir(docsDir, settings);
        List<String> names = fileNames(dir);
        if (names.isEmpty()) {
            // Docker Desktop crée un dossier vide sur un chemin absent : « en-US.json introuvable » y égarait.
            throw new CatalogUnavailableException("Le dossier " + dir.toAbsolutePath() + " (" + settings.docsDir()
                    + ") est vide : les fichiers du jeu n'y sont pas.", settings.docsAction());
        }
        Path structure = requireFile(matchingFile(dir, names, STRUCTURE_FILE, "au fichier de structure",
                settings.docsAction()), settings.docsDir(), settings.docsAction());
        Path localized = requireFile(matchingFile(dir, names, language + ".json", "à la langue " + language,
                settings.localeAction()), settings.locale(), settings.localeAction());
        try {
            this.catalog = DocsCatalogLoader.load(structure, localized);
        } catch (GameDataFormatException e) {
            throw new CatalogUnavailableException(
                    "Les fichiers du jeu dans " + dir.toAbsolutePath() + " ont un format inattendu : "
                            + e.getMessage(),
                    "Vérifier que " + settings.docsDirName() + " pointe sur les fichiers d'une version du jeu"
                            + " prise en charge ; après une mise à jour du jeu, lancer RealGameDataTest.",
                    e);
        }
        requireMapMaxima(catalog, mapMaxima);
        this.mapMaxima = Map.copyOf(mapMaxima);
        this.locale = Locale.forLanguageTag(language);
    }

    /**
     * Le solveur exige un maximum de la carte pour chaque source libre (poids de rareté). Une source nouvelle après un
     * patch du jeu ferait échouer chaque plan : on l'arrête au chargement (revue Dylan Dog ; RealGameDataTest R-07 ne
     * tourne qu'avec les vraies données).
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

    private static Path docsDir(String value, Settings settings) {
        if (value == null || value.isBlank()) {
            throw new CatalogUnavailableException(
                    "La " + settings.docsDir() + " est vide : le dossier des fichiers du jeu n'est pas configuré.",
                    settings.docsAction());
        }
        Path dir;
        try {
            dir = Path.of(value);
        } catch (InvalidPathException e) {
            throw new CatalogUnavailableException(
                    "La " + settings.docsDir() + " n'est pas un chemin valide : " + value, settings.docsAction(), e);
        }
        if (!Files.isDirectory(dir)) {
            throw new CatalogUnavailableException(
                    "Le dossier " + dir.toAbsolutePath() + " (" + settings.docsDir()
                            + ") n'existe pas ou n'est pas un dossier.",
                    settings.docsAction());
        }
        if (!Files.isReadable(dir) || !Files.isExecutable(dir)) {
            throw new CatalogUnavailableException(
                    "Le dossier " + dir.toAbsolutePath() + " (" + settings.docsDir()
                            + ") n'est pas lisible par l'utilisateur de l'application.",
                    READ_ACTION);
        }
        return dir;
    }

    /** Les noms des fichiers du dossier, lus une fois pour la structure et la langue. */
    private static List<String> fileNames(Path dir) {
        // Fichiers seulement : un sous-dossier de ce nom ne doit ni gagner ni rendre le choix ambigu (revue Dylan Dog).
        try (Stream<Path> files = Files.list(dir)) {
            return files.filter(Files::isRegularFile).map(file -> file.getFileName().toString()).toList();
        } catch (IOException | UncheckedIOException | DirectoryIteratorException e) {
            // L'ouverture lève une IOException, le parcours et la fermeture des exceptions non vérifiées : toutes
            // doivent finir en message français, que le REST et le MCP savent afficher.
            throw new CatalogUnavailableException("Le dossier " + dir.toAbsolutePath() + " ne peut pas être lu ("
                    + e.getClass().getSimpleName() + ").", READ_ACTION, e);
        }
    }

    /**
     * Le fichier de structure ou de langue (D-113) : {@code wanted}, ou l'unique fichier du dossier de ce nom à la casse
     * près ({@code en-us} trouve {@code en-US.json} sous Linux aussi). Sans aucun, le chemin exact, que
     * {@link #requireFile} dit introuvable.
     */
    private static Path matchingFile(Path dir, List<String> names, String wanted, String purpose, String action) {
        List<String> found = matchingFiles(names, wanted);
        if (found.size() > 1) {
            throw new CatalogUnavailableException("Plusieurs fichiers correspondent " + purpose + " dans "
                    + dir.toAbsolutePath() + " : " + String.join(", ", found) + ".", action);
        }
        return dir.resolve(found.isEmpty() ? wanted : found.getFirst());
    }

    /**
     * Parmi les noms de fichiers d'un dossier, ceux qui désignent {@code wanted} : le nom exact s'il y est, sinon ceux qui
     * lui sont égaux à la casse près, triés (plusieurs seulement sur un système de fichiers sensible à la casse).
     */
    static List<String> matchingFiles(Collection<String> names, String wanted) {
        if (names.contains(wanted)) {
            return List.of(wanted);
        }
        return names.stream().filter(name -> name.equalsIgnoreCase(wanted)).sorted().toList();
    }

    private static Path requireFile(Path file, String setting, String action) {
        if (!Files.isRegularFile(file)) {
            throw new CatalogUnavailableException(
                    "Le fichier " + file.toAbsolutePath() + " est introuvable (" + setting + ").", action);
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
