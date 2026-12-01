package com.satisfactorycopilot.mcp;

import com.satisfactorycopilot.application.FixtureCatalog;
import com.satisfactorycopilot.application.catalog.CatalogQueries;
import com.satisfactorycopilot.application.catalog.CatalogSource;
import com.satisfactorycopilot.application.planning.PlanningUseCase;
import com.satisfactorycopilot.application.tools.CopilotTools;
import com.satisfactorycopilot.application.tools.ToolCatalog;
import com.satisfactorycopilot.application.tools.ToolDefinition;
import com.satisfactorycopilot.solver.ProductionPlanner;
import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.server.McpServerFeatures.SyncToolSpecification;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import io.modelcontextprotocol.spec.McpSchema.Tool;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Le MCP expose le catalogue d'outils tel quel (D-129) : rien n'est réécrit en route. */
class ToolDefinitionsTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final CatalogSource source = FixtureCatalog.catalogSource();
    private final List<ToolDefinition> catalog = ToolCatalog.all(new CopilotTools(source,
            new CatalogQueries(source, Map.of()), new PlanningUseCase(source, new ProductionPlanner())));
    private final List<SyncToolSpecification> specs = ToolDefinitions.all(catalog, McpJsonDefaults.getMapper());

    /** Le schéma tel que le SDK l'a lu, relu en arbre JSON pour le comparer au texte du catalogue. */
    private static JsonNode tree(Map<String, Object> schema) {
        return JSON.readTree(JSON.writeValueAsString(schema));
    }

    @Test
    void each_mcp_tool_is_its_catalog_entry_unchanged() {
        assertThat(specs).hasSameSizeAs(catalog);
        for (int i = 0; i < catalog.size(); i++) {
            ToolDefinition definition = catalog.get(i);
            Tool tool = specs.get(i).tool();

            assertThat(tool.name()).isEqualTo(definition.name());
            assertThat(tool.title()).isEqualTo(definition.title());
            assertThat(tool.description()).isEqualTo(definition.description());
            assertThat(tree(tool.inputSchema())).isEqualTo(JSON.readTree(definition.inputSchema()));
            assertThat(tree(tool.outputSchema())).isEqualTo(JSON.readTree(definition.outputSchema()));
        }
    }

    @Test
    void every_mcp_tool_is_annotated_read_only_and_idempotent() {
        assertThat(specs).extracting(SyncToolSpecification::tool).allSatisfy(tool -> {
            assertThat(tool.annotations().title()).isEqualTo(tool.title());
            assertThat(tool.annotations().readOnlyHint()).isTrue();
            assertThat(tool.annotations().destructiveHint()).isFalse();
            assertThat(tool.annotations().idempotentHint()).isTrue();
            assertThat(tool.annotations().openWorldHint()).isFalse();
        });
    }

    @Test
    void a_success_is_structured_content_and_an_error_is_text_with_is_error() {
        SyncToolSpecification search = specs.getFirst();

        CallToolResult found = search.callHandler().apply(null, new CallToolRequest("search_items",
                Map.of("query", "caoutchouc"), null));
        CallToolResult refused = search.callHandler().apply(null, new CallToolRequest("search_items",
                Map.of("query", "c"), null));

        assertThat(found.isError()).isFalse();
        assertThat(found.structuredContent()).isNotNull();
        assertThat(refused.isError()).isTrue();
        assertThat(refused.structuredContent()).isNull();
    }

    @Test
    void missing_arguments_are_read_as_an_empty_object() {
        SyncToolSpecification mam = specs.get(2);

        CallToolResult result = mam.callHandler().apply(null, new CallToolRequest("list_mam_research", null, null));

        assertThat(result.isError()).isFalse();
    }
}
