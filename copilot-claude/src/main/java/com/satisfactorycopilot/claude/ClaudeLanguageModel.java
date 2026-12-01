package com.satisfactorycopilot.claude;

import com.satisfactorycopilot.application.assistant.LanguageModel;
import com.satisfactorycopilot.application.assistant.ModelException;
import com.satisfactorycopilot.application.assistant.ModelException.Kind;
import com.satisfactorycopilot.application.assistant.ModelListener;
import com.satisfactorycopilot.application.assistant.ModelReply;
import com.satisfactorycopilot.application.assistant.ModelRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Objects;

/**
 * Le port {@link LanguageModel} sur l'API Messages de Claude, en flux (D-127) : {@code java.net.http.HttpClient} du JDK
 * et Jackson 3, sans SDK.
 *
 * <p>La clé ne sort que dans l'en-tête {@code x-api-key} de chaque requête. Elle n'est ni journalisée, ni dans un
 * message d'erreur, ni dans {@link #toString()}. Aucune erreur n'est rejouée ici : l'utilisateur décide (D-134).
 */
public final class ClaudeLanguageModel implements LanguageModel {

    private static final Logger LOG = LoggerFactory.getLogger(ClaudeLanguageModel.class);

    public static final URI DEFAULT_BASE_URL = URI.create("https://api.anthropic.com");
    public static final Duration DEFAULT_CONNECT_TIMEOUT = Duration.ofSeconds(10);
    public static final Duration DEFAULT_IDLE_TIMEOUT = Duration.ofSeconds(120);

    private static final String API_VERSION = "2023-06-01";

    private final String apiKey;
    private final URI endpoint;
    private final Duration idleTimeout;
    private final HttpClient client;

    /**
     * @param apiKey         clé de l'API ; les espaces autour sont ignorés
     * @param baseUrl        racine de l'API, sans {@code /v1/messages} ; changée par les tests pour un faux serveur
     * @param connectTimeout délai pour établir la connexion
     * @param idleTimeout    silence maximal du flux : sans réponse ni ligne pendant ce délai, l'appel échoue en
     *                       {@code UNREACHABLE}
     * @throws IllegalArgumentException clé vide ou illisible dans un en-tête, délai nul ou négatif
     */
    public ClaudeLanguageModel(String apiKey, URI baseUrl, Duration connectTimeout, Duration idleTimeout) {
        Objects.requireNonNull(apiKey, "La clé de l'API est obligatoire.");
        Objects.requireNonNull(baseUrl, "L'URL de l'API est obligatoire.");
        // Le JDK recopie une valeur d'en-tête invalide dans son message d'erreur : on la refuse ici, sans la citer.
        String key = apiKey.strip();
        if (key.isEmpty() || !key.chars().allMatch(c -> c > 0x20 && c < 0x7f)) {
            throw new IllegalArgumentException("La clé de l'API est vide ou contient des caractères interdits.");
        }
        if (connectTimeout.isZero() || connectTimeout.isNegative() || idleTimeout.isZero()
                || idleTimeout.isNegative()) {
            throw new IllegalArgumentException("Les délais doivent être strictement positifs.");
        }
        this.apiKey = key;
        this.endpoint = URI.create(baseUrl.toString().replaceAll("/+$", "") + "/v1/messages");
        this.idleTimeout = idleTimeout;
        this.client = HttpClient.newBuilder().connectTimeout(connectTimeout).build();
    }

    /** L'API publique, avec les délais par défaut (connexion 10 s, inactivité 120 s). */
    public ClaudeLanguageModel(String apiKey) {
        this(apiKey, DEFAULT_BASE_URL, DEFAULT_CONNECT_TIMEOUT, DEFAULT_IDLE_TIMEOUT);
    }

    @Override
    public ModelReply stream(ModelRequest request, ModelListener listener) {
        HttpRequest http = HttpRequest.newBuilder(endpoint)
                // Borne l'attente des en-têtes de la réponse ; le silence du flux est surveillé par LineSource.
                .timeout(idleTimeout)
                .header("x-api-key", apiKey)
                .header("anthropic-version", API_VERSION)
                .header("content-type", "application/json")
                .header("accept", "text/event-stream")
                .POST(HttpRequest.BodyPublishers.ofString(RequestBody.of(request), StandardCharsets.UTF_8))
                .build();
        HttpResponse<InputStream> response = send(http);
        String requestId = response.headers().firstValue("request-id").orElse("?");
        try (LineSource lines = new LineSource(response.body(), idleTimeout)) {
            if (response.statusCode() / 100 != 2) {
                throw ApiErrors.ofResponse(response.statusCode(), readBody(lines),
                        response.headers().firstValue("retry-after").orElse(null), requestId);
            }
            ModelReply reply = readStream(lines, new ReplyAssembler(listener, requestId));
            LOG.debug("Réponse de l'API Claude : request-id={}, arrêt={}, usage={}", requestId, reply.stop(),
                    reply.usage());
            return reply;
        } catch (ModelException e) {
            if (e.kind() == Kind.UNREACHABLE) {
                LOG.warn("API Claude injoignable ou muette : {} (request-id={})", e.getMessage(), requestId);
            }
            throw e;
        }
    }

    private HttpResponse<InputStream> send(HttpRequest request) {
        try {
            return client.send(request, HttpResponse.BodyHandlers.ofInputStream());
        } catch (IOException e) {
            LOG.warn("API Claude injoignable : {}", e.getClass().getSimpleName());
            throw new ModelException(Kind.UNREACHABLE,
                    "Le service Claude ne répond pas (" + e.getClass().getSimpleName() + ").", null, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ModelException(Kind.UNREACHABLE, "Appel au modèle interrompu.", null, e);
        }
    }

    /** Le corps d'une erreur, borné : c'est un petit JSON. */
    private static String readBody(LineSource lines) {
        StringBuilder body = new StringBuilder();
        for (String line = lines.next(); line != null && body.length() < 65_536; line = lines.next()) {
            body.append(line).append('\n');
        }
        return body.toString();
    }

    /** Lit les lignes SSE ({@code event:}, {@code data:}, blocs séparés par une ligne vide) jusqu'à {@code message_stop}. */
    private static ModelReply readStream(LineSource lines, ReplyAssembler assembler) {
        String event = null;
        StringBuilder data = new StringBuilder();
        for (String line = lines.next(); ; line = lines.next()) {
            if (line == null || line.isEmpty()) {
                if (dispatch(event, data, assembler)) {
                    return assembler.reply();
                }
                event = null;
                data.setLength(0);
                if (line == null) {
                    throw new ModelException(Kind.UNREACHABLE,
                            "Le flux du modèle s'est arrêté avant la fin de la réponse.");
                }
            } else if (!line.startsWith(":")) {
                int colon = line.indexOf(':');
                String field = colon < 0 ? line : line.substring(0, colon);
                String value = colon < 0 ? "" : line.substring(colon + 1);
                if (value.startsWith(" ")) {
                    value = value.substring(1);
                }
                if (field.equals("event")) {
                    event = value;
                } else if (field.equals("data")) {
                    data.append(data.isEmpty() ? "" : "\n").append(value);
                }
            }
        }
    }

    /** @return vrai si l'événement était le dernier */
    private static boolean dispatch(String event, StringBuilder data, ReplyAssembler assembler) {
        if (data.isEmpty()) {
            return false;
        }
        JsonNode node;
        try {
            node = Json.MAPPER.readTree(data.toString());
        } catch (JacksonException e) {
            throw new ModelException(Kind.UNREACHABLE, "Un événement du flux du modèle est illisible.", null, e);
        }
        String type = event != null && !event.isBlank() ? event : node.path("type").asString("");
        return assembler.accept(type, node);
    }

    /** Sans la clé, que le texte par défaut d'un objet n'afficherait pas mais qu'un outil de débogage pourrait. */
    @Override
    public String toString() {
        return "ClaudeLanguageModel[" + endpoint + "]";
    }
}
