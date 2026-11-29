package com.satisfactorycopilot.mcp;

import io.modelcontextprotocol.json.McpJsonMapper;
import io.modelcontextprotocol.server.McpServerFeatures.SyncToolSpecification;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import io.modelcontextprotocol.spec.McpSchema.Tool;
import io.modelcontextprotocol.spec.McpSchema.ToolAnnotations;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/**
 * Déclaration des outils pour le SDK MCP (D-59, D-62) : noms, descriptions, schémas d'entrée et de sortie, et
 * branchement sur {@link CopilotTools}. Les descriptions sont en anglais, mieux suivi par les modèles (point 1 de la
 * spec) ; les noms d'items et les messages restent en français.
 */
final class ToolDefinitions {

    private ToolDefinitions() {
    }

    static List<SyncToolSpecification> all(CopilotTools tools, McpJsonMapper json) {
        return List.of(
                spec(json, "search_items", "Search items",
                        """
                        Find Satisfactory items by name (French or English, partial, accents and case ignored) or by \
                        class id. Use it first to turn what the player says ("computers", "ordinateurs") into the \
                        itemId that plan_production expects. Exact matches come first, then word starts, then \
                        substrings. `limitable` is true for raw resources that resourceLimits can cap.""",
                        SEARCH_INPUT, SEARCH_OUTPUT, tools::searchItems),
                spec(json, "list_alternate_recipes", "List alternate recipes",
                        """
                        List the alternate recipes (unlocked by hard drives), sorted by name. Pass itemId to keep \
                        only those that produce that item. Alternates are never used by plan_production unless \
                        their ids are passed in alternateRecipeIds, or a research passed in mamResearchIds grants \
                        them (list_mam_research shows them with alternate: true).""",
                        ALTERNATES_INPUT, ALTERNATES_OUTPUT, tools::listAlternateRecipes),
                spec(json, "list_mam_research", "List MAM research",
                        """
                        List the MAM research the player can declare as done, grouped by research tree (Sulfur, \
                        Caterium, Mycelia...), with the production recipes each one unlocks. Only research that \
                        unlocks at least one production recipe is listed. Pass the ids of the research the player \
                        has completed in plan_production's mamResearchIds; a research does not imply the ones \
                        before it in its tree, so pass each one.""",
                        NO_INPUT, MAM_OUTPUT, tools::listMamResearch),
                spec(json, "plan_production", "Plan production",
                        """
                        Compute an optimal production plan with a linear-programming solver: recipes, machine \
                        counts (with a whole-machine proposal at a clock speed), raw resources, by-products and \
                        power. mode FIXED (default): targets are rates per minute to reach exactly; if the \
                        resource limits cannot sustain them, status is PARTIAL with the reachable share (scale) \
                        and the bottlenecks. mode MAXIMISE: targets are proportions, and the plan is the largest \
                        multiple (scale) the resource limits allow; UNBOUNDED means nothing limits it. \
                        resourceLimits caps raw resource extraction per minute, from 0 (the player has none) to 1e6; \
                        resources left out use the whole map's maximum, and from tier 9 the Converter can turn \
                        them into a capped ore, so cap every resource the player can really extract. tier (0-9, \
                        default 9) unlocks the milestones up to that tier; MAM research is unlocked only through \
                        mamResearchIds (ids from list_mam_research), one by one, with all its recipes. Item names \
                        in the result are in French.""",
                        PLAN_INPUT, PLAN_OUTPUT, tools::planProduction));
    }

    private static SyncToolSpecification spec(McpJsonMapper json, String name, String title, String description,
                                              String input, String output,
                                              Function<Map<String, Object>, ToolOutcome> handler) {
        Tool tool = Tool.builder()
                .name(name)
                .title(title)
                .description(description)
                .inputSchema(json, input)
                .outputSchema(json, output)
                // Lecture seule, sans effet hors du serveur : le client peut l'appeler sans confirmation.
                .annotations(new ToolAnnotations(title, true, false, true, false, null))
                .build();
        return SyncToolSpecification.builder()
                .tool(tool)
                .callHandler((exchange, request) -> toResult(
                        handler.apply(Objects.requireNonNullElse(request.arguments(), Map.of()))))
                .build();
    }

    private static CallToolResult toResult(ToolOutcome outcome) {
        CallToolResult.Builder result = CallToolResult.builder().addTextContent(outcome.text()).isError(outcome.error());
        if (!outcome.error()) {
            result.structuredContent(outcome.structured());
        }
        return result.build();
    }

    /** Liste de {@code {itemId, ratePerMinute}} ; {@code %s} reçoit le schéma du débit. */
    private static final String RATES = """
            {"type": "array", "items": {"type": "object", "properties": {
                "itemId": {"type": "string", "description": "Item class id, from search_items"},
                "ratePerMinute": %s},
              "required": ["itemId", "ratePerMinute"], "additionalProperties": false}}""";

    private static final String TARGETS = RATES.formatted("""
            {"type": "number"}""");

    /** Bornes de {@code PlanQueryValidator} (D-75). */
    private static final String LIMITS = RATES.formatted("""
            {"type": "number", "minimum": 0, "maximum": 1000000}""");

    private static final String NAMED = """
            {"type": "object", "properties": {"id": {"type": "string"}, "name": {"type": "string"}}}""";

    private static final String SEARCH_INPUT = """
            {"type": "object", "properties": {
              "query": {"type": "string", "minLength": 2, "description": "Name or id, at least 2 letters or digits"},
              "limit": {"type": "integer", "minimum": 1, "maximum": 50, "default": 20}},
             "required": ["query"], "additionalProperties": false}""";

    private static final String SEARCH_OUTPUT = """
            {"type": "object", "properties": {"items": {"type": "array", "items": {"type": "object", "properties": {
              "id": {"type": "string"}, "name": {"type": "string"}, "englishName": {"type": "string"},
              "form": {"type": "string"}, "rawResource": {"type": "boolean"}, "limitable": {"type": "boolean"}}}}},
             "required": ["items"]}""";

    private static final String ALTERNATES_INPUT = """
            {"type": "object", "properties": {
              "itemId": {"type": "string", "description": "Keep only the alternates producing this item"}},
             "additionalProperties": false}""";

    private static final String ALTERNATES_OUTPUT = """
            {"type": "object", "properties": {"recipes": {"type": "array", "items": {"type": "object", "properties": {
              "id": {"type": "string"}, "name": {"type": "string"}, "machine": %s,
              "products": {"type": "array", "items": %s}}}}},
             "required": ["recipes"]}""".formatted(NAMED, NAMED);

    private static final String NO_INPUT = """
            {"type": "object", "properties": {}, "additionalProperties": false}""";

    private static final String MAM_OUTPUT = """
            {"type": "object", "properties": {"trees": {"type": "array", "items": {"type": "object", "properties": {
              "id": {"type": "string"}, "name": {"type": "string"},
              "researches": {"type": "array", "items": {"type": "object", "properties": {
                "id": {"type": "string"}, "name": {"type": "string"},
                "recipes": {"type": "array", "items": {"type": "object", "properties": {
                  "id": {"type": "string"}, "name": {"type": "string"}, "alternate": {"type": "boolean"}}}}}}}}}}},
             "required": ["trees"]}""";

    private static final String PLAN_INPUT = """
            {"type": "object", "properties": {
              "targets": %s,
              "mode": {"type": "string", "enum": ["FIXED", "MAXIMISE"], "default": "FIXED",
                       "description": "FIXED: targets are rates per minute. MAXIMISE: targets are proportions."},
              "tier": {"type": "integer", "minimum": 0, "maximum": 9, "default": 9},
              "alternateRecipeIds": {"type": "array", "items": {"type": "string"},
                                     "description": "Alternate recipe ids from list_alternate_recipes"},
              "resourceLimits": %s,
              "mamResearchIds": {"type": "array", "items": {"type": "string"},
                                 "description": "Completed MAM research ids from list_mam_research"}},
             "required": ["targets"], "additionalProperties": false}""".formatted(TARGETS, LIMITS);

    private static final String PLAN_OUTPUT = """
            {"type": "object", "properties": {
              "status": {"type": "string", "enum": ["OPTIMAL", "PARTIAL", "UNBOUNDED"]},
              "mode": {"type": "string"},
              "scale": {"type": "number"},
              "message": {"type": "string"},
              "targets": {"type": "array"},
              "bottlenecks": {"type": "array"},
              "steps": {"type": "array"},
              "rawResources": {"type": "array"},
              "byproducts": {"type": "array"},
              "summary": {"type": "object"}},
             "required": ["status", "mode"]}""";
}
