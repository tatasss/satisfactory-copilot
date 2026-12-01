package com.satisfactorycopilot.application.tools;

import com.satisfactorycopilot.application.FixtureCatalog;
import com.satisfactorycopilot.application.catalog.CatalogQueries;
import com.satisfactorycopilot.application.catalog.CatalogSource;
import com.satisfactorycopilot.application.planning.PlanningUseCase;
import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.solver.ProductionPlanner;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Map;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;

class ToolCatalogTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final CatalogSource source = FixtureCatalog.catalogSource();
    private final CopilotTools tools = new CopilotTools(source,
            new CatalogQueries(source, Map.of(ItemId.of("Desc_Rubber_C"), "Rubber")),
            new PlanningUseCase(source, new ProductionPlanner()));
    private final List<ToolDefinition> catalog = ToolCatalog.all(tools);

    private ToolDefinition tool(String name) {
        return catalog.stream().filter(definition -> definition.name().equals(name)).findFirst().orElseThrow();
    }

    @Test
    void the_catalog_lists_the_four_tools_in_order() {
        assertThat(catalog).extracting(ToolDefinition::name)
                .containsExactly("search_items", "list_alternate_recipes", "list_mam_research", "plan_production");
        assertThat(catalog).extracting(ToolDefinition::title)
                .containsExactly("Search items", "List alternate recipes", "List MAM research", "Plan production");
        assertThat(catalog).allSatisfy(definition -> assertThat(definition.description()).isNotBlank());
    }

    @Test
    void every_schema_is_a_json_object_schema() {
        assertThat(catalog).allSatisfy(definition -> {
            assertThat(JSON.readTree(definition.inputSchema()).path("type").asString()).isEqualTo("object");
            assertThat(JSON.readTree(definition.outputSchema()).path("type").asString()).isEqualTo("object");
        });
    }

    @Test
    void plan_production_requires_targets_and_refuses_extra_arguments() {
        JsonNode input = JSON.readTree(tool("plan_production").inputSchema());

        assertThat(input.path("required")).extracting(JsonNode::asString).containsExactly("targets");
        assertThat(input.path("additionalProperties").asBoolean(true)).isFalse();
        assertThat(input.path("properties").propertyNames())
                .containsExactly("targets", "mode", "tier", "alternateRecipeIds", "resourceLimits",
                        "mamResearchIds");
    }

    @Test
    void each_handler_calls_its_tool() {
        Map<String, Function<Map<String, Object>, ToolOutcome>> direct = Map.of(
                "search_items", tools::searchItems,
                "list_alternate_recipes", tools::listAlternateRecipes,
                "list_mam_research", tools::listMamResearch,
                "plan_production", tools::planProduction);
        Map<String, Map<String, Object>> arguments = Map.of(
                "search_items", Map.of("query", "caoutchouc"),
                "list_alternate_recipes", Map.of(),
                "list_mam_research", Map.of(),
                "plan_production", Map.of("targets",
                        List.of(Map.of("itemId", "Desc_HeavyOilResidue_C", "ratePerMinute", 20))));

        assertThat(catalog).allSatisfy(definition -> {
            Map<String, Object> args = arguments.get(definition.name());
            assertThat(definition.handler().apply(args)).isEqualTo(direct.get(definition.name()).apply(args));
        });
    }
}
