package com.satisfactorycopilot.claude;

import com.satisfactorycopilot.application.assistant.ModelBlock;
import com.satisfactorycopilot.application.assistant.ModelMessage;
import com.satisfactorycopilot.application.assistant.ModelRequest;
import com.satisfactorycopilot.application.tools.ToolDefinition;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Le corps JSON de {@code POST /v1/messages} (D-132).
 *
 * <p>Ce que le corps ne contient jamais : {@code temperature}, {@code top_p}, {@code top_k} (refusés par les modèles
 * récents) ni {@code tool_choice} {@code any} ou {@code tool} (la réflexion adaptative les interdit). Le dernier appel
 * d'une question coupe les outils par {@code tool_choice: none} et non en les retirant, pour garder le cache.
 */
final class RequestBody {

    private RequestBody() {
    }

    static String of(ModelRequest request) {
        ObjectNode body = Json.MAPPER.createObjectNode();
        body.put("model", request.model());
        body.put("max_tokens", request.maxOutputTokens());
        body.put("stream", true);
        body.putObject("thinking").put("type", "adaptive");
        body.putObject("output_config").put("effort", request.effort());
        if (request.system() != null && !request.system().isBlank()) {
            ObjectNode system = body.putArray("system").addObject();
            system.put("type", "text");
            system.put("text", request.system());
            ephemeral(system);
        }
        if (!request.tools().isEmpty()) {
            body.set("tools", tools(request));
            body.putObject("tool_choice").put("type", request.toolsEnabled() ? "auto" : "none");
        }
        ArrayNode messages = body.putArray("messages");
        ArrayNode lastContent = null;
        for (ModelMessage message : request.messages()) {
            ObjectNode node = messages.addObject();
            node.put("role", message.role() == ModelMessage.Role.USER ? "user" : "assistant");
            ArrayNode content = node.putArray("content");
            for (ModelBlock block : message.blocks()) {
                content.add(block(block));
            }
            lastContent = content;
        }
        cacheLastBlock(lastContent);
        return Json.MAPPER.writeValueAsString(body);
    }

    /**
     * Troisième point de cache (au plus quatre permis) : le dernier bloc du dernier message, pour que les tours d'outils
     * d'une même question relisent tout ce qui précède. Une réflexion ne peut pas porter le marqueur : elle est passée.
     */
    private static void cacheLastBlock(ArrayNode lastContent) {
        if (lastContent == null || lastContent.isEmpty()) {
            return;
        }
        ObjectNode last = (ObjectNode) lastContent.get(lastContent.size() - 1);
        String type = last.path("type").asString("");
        if (!type.equals("thinking") && !type.equals("redacted_thinking")) {
            ephemeral(last);
        }
    }

    /** Le cache couvre tout le préfixe jusqu'au marqueur : un sur le dernier outil (le système et les messages ont le leur). */
    private static ArrayNode tools(ModelRequest request) {
        ArrayNode tools = Json.MAPPER.createArrayNode();
        for (ToolDefinition tool : request.tools()) {
            ObjectNode node = tools.addObject();
            node.put("name", tool.name());
            node.put("description", tool.description());
            node.set("input_schema", Json.MAPPER.readTree(tool.inputSchema()));
        }
        ephemeral((ObjectNode) tools.get(tools.size() - 1));
        return tools;
    }

    private static ObjectNode block(ModelBlock block) {
        ObjectNode node = Json.MAPPER.createObjectNode();
        switch (block) {
            case ModelBlock.Text text -> {
                node.put("type", "text");
                node.put("text", text.text());
            }
            case ModelBlock.ToolUse use -> {
                node.put("type", "tool_use");
                node.put("id", use.id());
                node.put("name", use.name());
                node.set("input", input(use.inputJson()));
            }
            case ModelBlock.ToolResult result -> {
                node.put("type", "tool_result");
                node.put("tool_use_id", result.toolUseId());
                node.put("content", result.text());
                node.put("is_error", result.error());
            }
            // Le bloc du fournisseur revient tel qu'il est parti : la signature de la réflexion est vérifiée.
            case ModelBlock.Opaque opaque -> {
                return (ObjectNode) Json.MAPPER.readTree(opaque.rawJson());
            }
        }
        return node;
    }

    /** L'entrée d'un outil : un objet JSON, sinon {@code {}} (l'API refuse autre chose, et un test n'a pas à lever). */
    private static JsonNode input(String json) {
        try {
            JsonNode node = json == null ? null : Json.MAPPER.readTree(json);
            if (node != null && node.isObject()) {
                return node;
            }
        } catch (JacksonException e) {
            // Entrée illisible : remplacée par un objet vide ci-dessous.
        }
        return Json.MAPPER.createObjectNode();
    }

    private static void ephemeral(ObjectNode node) {
        node.putObject("cache_control").put("type", "ephemeral");
    }
}
