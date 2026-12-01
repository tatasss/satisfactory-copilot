package com.satisfactorycopilot.mcp;

import com.satisfactorycopilot.application.catalog.CatalogQueries;
import com.satisfactorycopilot.application.catalog.CatalogSource;
import com.satisfactorycopilot.application.catalog.CatalogUnavailableException;
import com.satisfactorycopilot.application.catalog.DocsDirectoryCatalogSource;
import com.satisfactorycopilot.application.planning.PlanningUseCase;
import com.satisfactorycopilot.application.tools.CopilotTools;
import com.satisfactorycopilot.application.tools.ToolCatalog;
import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.Item;
import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.gamedata.DocsCatalogLoader;
import com.satisfactorycopilot.gamedata.GameDataFormatException;
import com.satisfactorycopilot.gamedata.MapMaxima;
import com.satisfactorycopilot.solver.ProductionPlanner;
import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.json.McpJsonMapper;
import io.modelcontextprotocol.server.McpServer;
import io.modelcontextprotocol.server.McpSyncServer;
import io.modelcontextprotocol.server.transport.StdioServerTransportProvider;
import io.modelcontextprotocol.spec.McpSchema.ServerCapabilities;
import org.slf4j.LoggerFactory;

import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Point d'entrée du serveur MCP en stdio (D-58, D-61) : le client le lance comme sous-processus et lui parle sur
 * stdin / stdout. stdout est le canal du protocole : rien d'autre n'y écrit, les logs partent sur stderr
 * ({@code simplelogger.properties}). Le processus s'arrête quand le client ferme stdin.
 */
public final class McpMain {

    static final String DOCS_DIR = "SATISFACTORY_DOCS_DIR";
    static final String LOCALE = "COPILOT_GAME_DATA_LOCALE";
    static final String DEFAULT_LOCALE = "fr";
    static final String VERSION = "0.1.0";
    private static final String CANNOT_START = "Satisfactory Copilot (MCP) ne peut pas démarrer : ";

    static final DocsDirectoryCatalogSource.Settings SETTINGS = new DocsDirectoryCatalogSource.Settings(
            DOCS_DIR,
            "variable d'environnement " + DOCS_DIR,
            "variable d'environnement " + LOCALE,
            "Définir " + DOCS_DIR + " dans la configuration du client MCP (.mcp.json, champ env) : le dossier"
                    + " CommunityResources/Docs de l'installation du jeu, qui contient en-US.json.",
            "Choisir dans " + LOCALE + " une langue dont le fichier existe dans ce dossier"
                    + " (par exemple fr pour fr.json, en-US pour en-US.json).");

    /** Même règle que la propriété du REST : une étiquette de langue, jamais un chemin (le nom du fichier en dépend). */
    private static final Pattern LANGUAGE_TAG = Pattern.compile("[A-Za-z]{2,3}(-[A-Za-z0-9]{2,8})*");

    private McpMain() {
    }

    public static void main(String[] args) throws InterruptedException {
        // Sous Windows, stderr suit la page de code du système : le client MCP, qui le lit en UTF-8, abîmerait les
        // accents. Fixé avant le premier logger, que slf4j-simple attache au System.err du moment.
        System.setErr(new PrintStream(new FileOutputStream(FileDescriptor.err), true, StandardCharsets.UTF_8));
        System.exit(run(System.getenv(), System.in, System.out, System.err));
    }

    /** @return le code de sortie : 0 à la fermeture de stdin, 1 si les données du jeu ne se chargent pas */
    static int run(Map<String, String> env, InputStream in, PrintStream out, PrintStream err)
            throws InterruptedException {
        return run(env, in, out, err, McpMain::tools);
    }

    /** {@link #run(Map, InputStream, PrintStream, PrintStream)}, avec la fabrique des outils à éprouver. */
    static int run(Map<String, String> env, InputStream in, PrintStream out, PrintStream err,
                   Function<Map<String, String>, CopilotTools> toolsFactory) throws InterruptedException {
        CopilotTools tools;
        try {
            tools = toolsFactory.apply(env);
        } catch (CatalogUnavailableException e) {
            // Avant toute ouverture du protocole : le client affiche stderr quand le serveur ne démarre pas.
            err.println(CANNOT_START + e.getMessage());
            err.println("Correction : " + e.action());
            return 1;
        } catch (RuntimeException e) {
            // Cause imprévue (lecture interrompue, ressource absente du jar…) : un message français d'abord, puis la
            // trace pour un rapport de bogue (D-111).
            err.println(CANNOT_START + "erreur inattendue en chargeant les données du jeu ("
                    + Objects.requireNonNullElse(e.getMessage(), e.getClass().getName()) + ").");
            err.println("Correction : vérifier que le dossier de " + DOCS_DIR + " est lisible et que ses fichiers sont"
                    + " ceux du jeu ; la trace suit pour un rapport de bogue.");
            e.printStackTrace(err);
            return 1;
        }
        CountDownLatch closed = new CountDownLatch(1);
        McpJsonMapper json = McpJsonDefaults.getMapper();
        McpSyncServer server = McpServer.sync(new StdioServerTransportProvider(json, signalEnd(in, closed), out))
                .serverInfo("satisfactory-copilot", VERSION)
                .capabilities(ServerCapabilities.builder().tools(false).build())
                // Les schémas d'entrée décrivent les outils au modèle ; la validation est celle de CopilotTools et de
                // PlanQueryValidator, dont les messages français nomment chaque champ (D-63). Celle du SDK passerait
                // avant, avec ses propres messages (revue Dylan Dog).
                .validateToolInputs(false)
                .tools(ToolDefinitions.all(ToolCatalog.all(tools), json))
                .build();
        LoggerFactory.getLogger(McpMain.class).info("Serveur MCP prêt");
        closed.await();
        server.closeGracefully();
        return 0;
    }

    static CopilotTools tools(Map<String, String> env) {
        String docsDir = env.get(DOCS_DIR);
        String locale = env.get(LOCALE) == null || env.get(LOCALE).isBlank() ? DEFAULT_LOCALE : env.get(LOCALE).strip();
        if (!LANGUAGE_TAG.matcher(locale).matches()) {
            throw new CatalogUnavailableException("La variable d'environnement " + LOCALE + " n'est pas une étiquette"
                    + " de langue : " + locale, SETTINGS.localeAction());
        }
        CatalogSource source = new DocsDirectoryCatalogSource(docsDir, locale, MapMaxima.load(), SETTINGS);
        CatalogQueries queries = new CatalogQueries(source, englishNames(source, Path.of(docsDir)));
        return new CopilotTools(source, queries, new PlanningUseCase(source, new ProductionPlanner()));
    }

    /**
     * Noms anglais pour la recherche (D-63) : {@code Item} ne porte que le nom localisé, d'où un second chargement de
     * {@code en-US.json} quand la langue n'est pas l'anglais. Seule la table des noms est gardée.
     */
    private static Map<ItemId, String> englishNames(CatalogSource source, Path docsDir) {
        if (source.locale().equals(Locale.forLanguageTag("en-US"))) {
            return Map.of();
        }
        try {
            GameCatalog english = DocsCatalogLoader.load(docsDir.resolve(DocsDirectoryCatalogSource.STRUCTURE_FILE));
            return english.items().stream().collect(Collectors.toMap(Item::id, Item::name));
        } catch (GameDataFormatException e) {
            // Impossible si le catalogue localisé s'est chargé depuis le même fichier ; la recherche reste en français.
            LoggerFactory.getLogger(McpMain.class).warn("Noms anglais indisponibles, recherche dans la seule langue {} : {}", source.locale(),
                    e.getMessage());
            return Map.of();
        }
    }

    /** Laisse passer stdin tel quel et signale sa fin, pour arrêter le serveur avec le client. */
    private static InputStream signalEnd(InputStream in, CountDownLatch closed) {
        return new FilterInputStream(in) {
            @Override
            public int read() throws IOException {
                return ended(super.read());
            }

            @Override
            public int read(byte[] buffer, int offset, int length) throws IOException {
                return ended(super.read(buffer, offset, length));
            }

            private int ended(int read) {
                if (read < 0) {
                    closed.countDown();
                }
                return read;
            }

            @Override
            public void close() throws IOException {
                closed.countDown();
                super.close();
            }
        };
    }
}
