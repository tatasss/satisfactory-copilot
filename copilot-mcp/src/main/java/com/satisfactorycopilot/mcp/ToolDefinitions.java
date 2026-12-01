package com.satisfactorycopilot.mcp;

import com.satisfactorycopilot.application.tools.ToolDefinition;
import com.satisfactorycopilot.application.tools.ToolOutcome;
import io.modelcontextprotocol.json.McpJsonMapper;
import io.modelcontextprotocol.server.McpServerFeatures.SyncToolSpecification;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import io.modelcontextprotocol.spec.McpSchema.Tool;
import io.modelcontextprotocol.spec.McpSchema.ToolAnnotations;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Traduction du catalogue d'outils ({@link com.satisfactorycopilot.application.tools.ToolCatalog}, D-129) pour le SDK
 * MCP (D-59, D-62) : noms, descriptions et schémas tels quels, annotations de lecture seule, résultat en
 * {@code structuredContent} et en texte (D-63).
 */
final class ToolDefinitions {

    private ToolDefinitions() {
    }

    static List<SyncToolSpecification> all(List<ToolDefinition> definitions, McpJsonMapper json) {
        return definitions.stream().map(definition -> spec(json, definition)).toList();
    }

    private static SyncToolSpecification spec(McpJsonMapper json, ToolDefinition definition) {
        Tool tool = Tool.builder()
                .name(definition.name())
                .title(definition.title())
                .description(definition.description())
                .inputSchema(json, definition.inputSchema())
                .outputSchema(json, definition.outputSchema())
                // Lecture seule, sans effet hors du serveur : le client peut l'appeler sans confirmation.
                .annotations(new ToolAnnotations(definition.title(), true, false, true, false, null))
                .build();
        return SyncToolSpecification.builder()
                .tool(tool)
                .callHandler((exchange, request) -> toResult(definition.handler()
                        .apply(Objects.requireNonNullElse(request.arguments(), Map.<String, Object>of()))))
                .build();
    }

    private static CallToolResult toResult(ToolOutcome outcome) {
        CallToolResult.Builder result = CallToolResult.builder().addTextContent(outcome.text()).isError(outcome.error());
        if (!outcome.error()) {
            result.structuredContent(outcome.structured());
        }
        return result.build();
    }
}
