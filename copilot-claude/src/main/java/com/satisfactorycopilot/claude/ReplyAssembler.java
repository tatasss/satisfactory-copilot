package com.satisfactorycopilot.claude;

import com.satisfactorycopilot.application.assistant.ModelBlock;
import com.satisfactorycopilot.application.assistant.ModelListener;
import com.satisfactorycopilot.application.assistant.ModelReply;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Reconstitue la réponse d'un appel à partir des événements du flux SSE, dans l'ordre où ils arrivent
 * ({@code message_start}, {@code content_block_start} / {@code _delta} / {@code _stop}, {@code message_delta},
 * {@code message_stop}) :
 * <ul>
 *   <li>le texte part à l'écouteur au fil de l'eau, et le bloc est rendu entier à son {@code content_block_stop} ;</li>
 *   <li>les {@code input_json_delta} d'un appel d'outil sont mis bout à bout, {@code {}} s'il n'y en a pas ;</li>
 *   <li>une réflexion et sa signature, un {@code redacted_thinking} et tout bloc d'un type inconnu sortent en
 *       {@link ModelBlock.Opaque} : l'API vérifie leur signature quand ils sont rejoués dans le même tour.</li>
 * </ul>
 */
final class ReplyAssembler {

    private static final Logger LOG = LoggerFactory.getLogger(ReplyAssembler.class);

    /** Un bloc en cours de réception. */
    private static final class Pending {
        final String type;
        final ObjectNode start;
        final StringBuilder text = new StringBuilder();
        final StringBuilder json = new StringBuilder();
        final StringBuilder thinking = new StringBuilder();
        final StringBuilder signature = new StringBuilder();

        Pending(String type, ObjectNode start) {
            this.type = type;
            this.start = start;
        }
    }

    private final ModelListener listener;
    private final String requestId;
    private final List<ModelBlock> blocks = new ArrayList<>();
    private final Map<Integer, Pending> open = new HashMap<>();
    // Les compteurs sont cumulés par l'API : le plus grand vu de chacun est le bon.
    private long input;
    private long cacheRead;
    private long cacheWrite;
    private long output;
    private String stopReason;

    ReplyAssembler(ModelListener listener, String requestId) {
        this.listener = listener;
        this.requestId = requestId;
    }

    /**
     * Traite un événement.
     *
     * @return vrai à {@code message_stop}, après quoi la réponse est complète
     * @throws com.satisfactorycopilot.application.assistant.ModelException pour un événement {@code error}
     */
    boolean accept(String type, JsonNode data) {
        switch (type) {
            case "message_start" -> usage(data.path("message").path("usage"));
            case "content_block_start" -> start(data);
            case "content_block_delta" -> delta(data);
            case "content_block_stop" -> stop(data);
            case "message_delta" -> {
                String reason = data.path("delta").path("stop_reason").asString("");
                if (!reason.isEmpty()) {
                    stopReason = reason;
                }
                usage(data.path("usage"));
            }
            case "message_stop" -> {
                return true;
            }
            case "error" -> throw ApiErrors.ofStreamEvent(data, requestId);
            // Le flux est vivant : l'écouteur peut garder sa connexion ouverte pendant une longue réflexion.
            case "ping" -> listener.alive();
            default -> {
                // Tout événement que l'API ajouterait un jour : ignoré.
            }
        }
        return false;
    }

    ModelReply reply() {
        return new ModelReply(blocks, stop(), new ModelReply.Usage(input, cacheRead, cacheWrite, output));
    }

    private ModelReply.Stop stop() {
        String reason = stopReason == null ? "" : stopReason;
        return switch (reason) {
            case "end_turn", "stop_sequence" -> ModelReply.Stop.END;
            case "tool_use" -> ModelReply.Stop.TOOL_USE;
            case "max_tokens", "model_context_window_exceeded" -> ModelReply.Stop.MAX_TOKENS;
            case "refusal" -> ModelReply.Stop.REFUSAL;
            case "pause_turn" -> {
                // Un tour en pause : sans outil côté serveur, il ne doit pas arriver ; la réponse est rendue telle quelle.
                LOG.warn("Arrêt « pause_turn » reçu, traité comme une fin de réponse (request-id={}).", requestId);
                yield ModelReply.Stop.END;
            }
            default -> {
                LOG.warn("Raison d'arrêt inconnue « {} », traitée comme une fin de réponse (request-id={}).", reason,
                        requestId);
                yield ModelReply.Stop.END;
            }
        };
    }

    private void usage(JsonNode usage) {
        input = Math.max(input, usage.path("input_tokens").asLong(0));
        cacheRead = Math.max(cacheRead, usage.path("cache_read_input_tokens").asLong(0));
        cacheWrite = Math.max(cacheWrite, usage.path("cache_creation_input_tokens").asLong(0));
        output = Math.max(output, usage.path("output_tokens").asLong(0));
    }

    private void start(JsonNode data) {
        ObjectNode block = data.path("content_block") instanceof ObjectNode node ? node.deepCopy()
                : Json.MAPPER.createObjectNode();
        Pending pending = new Pending(block.path("type").asString(""), block);
        open.put(data.path("index").asInt(), pending);
        if (pending.type.equals("text")) {
            listener.textBlockStart();
            append(pending, block.path("text").asString(""));
        }
    }

    private void delta(JsonNode data) {
        Pending pending = open.get(data.path("index").asInt());
        JsonNode delta = data.path("delta");
        if (pending == null) {
            LOG.warn("Delta pour un bloc inconnu ignoré (request-id={}).", requestId);
            return;
        }
        switch (delta.path("type").asString("")) {
            case "text_delta" -> append(pending, delta.path("text").asString(""));
            case "input_json_delta" -> {
                pending.json.append(delta.path("partial_json").asString(""));
                listener.alive();
            }
            case "thinking_delta" -> {
                pending.thinking.append(delta.path("thinking").asString(""));
                listener.alive();
            }
            case "signature_delta" -> {
                pending.signature.append(delta.path("signature").asString(""));
                listener.alive();
            }
            default -> {
                // citations_delta et autres : sans effet sur ce que nous rejouons.
            }
        }
    }

    private void append(Pending pending, String text) {
        if (!text.isEmpty()) {
            pending.text.append(text);
            listener.text(text);
        }
    }

    private void stop(JsonNode data) {
        Pending pending = open.remove(data.path("index").asInt());
        if (pending == null) {
            return;
        }
        switch (pending.type) {
            case "text" -> {
                // L'API refuse un bloc de texte vide : on ne le garde pas.
                if (!pending.text.isEmpty()) {
                    blocks.add(new ModelBlock.Text(pending.text.toString()));
                }
            }
            case "tool_use" -> blocks.add(new ModelBlock.ToolUse(pending.start.path("id").asString(""),
                    pending.start.path("name").asString(""), toolInput(pending)));
            case "thinking" -> {
                ObjectNode node = Json.MAPPER.createObjectNode();
                node.put("type", "thinking");
                node.put("thinking", pending.start.path("thinking").asString("") + pending.thinking);
                node.put("signature", pending.start.path("signature").asString("") + pending.signature);
                blocks.add(new ModelBlock.Opaque(Json.MAPPER.writeValueAsString(node)));
            }
            default -> blocks.add(new ModelBlock.Opaque(Json.MAPPER.writeValueAsString(completed(pending))));
        }
    }

    /** Les arguments assemblés ; ceux du bloc de départ si le flux n'a envoyé aucun delta ; {@code {}} sinon. */
    private static String toolInput(Pending pending) {
        if (!pending.json.toString().isBlank()) {
            return pending.json.toString();
        }
        JsonNode start = pending.start.path("input");
        return start instanceof ObjectNode object && !object.isEmpty() ? Json.MAPPER.writeValueAsString(object) : "{}";
    }

    /** Le bloc de départ d'un type que nous ne lisons pas, complété de ce que ses deltas ont apporté. */
    private static ObjectNode completed(Pending pending) {
        ObjectNode node = pending.start;
        if (!pending.json.toString().isBlank()) {
            try {
                node.set("input", Json.MAPPER.readTree(pending.json.toString()));
            } catch (JacksonException e) {
                node.put("input", pending.json.toString());
            }
        }
        if (!pending.text.isEmpty()) {
            node.put("text", pending.text.toString());
        }
        return node;
    }
}
