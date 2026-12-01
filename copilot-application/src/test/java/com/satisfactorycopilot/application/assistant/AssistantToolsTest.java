package com.satisfactorycopilot.application.assistant;

import com.satisfactorycopilot.application.FixtureCatalog;
import com.satisfactorycopilot.application.catalog.CatalogQueries;
import com.satisfactorycopilot.application.catalog.CatalogSource;
import com.satisfactorycopilot.application.factory.FactoryReport;
import com.satisfactorycopilot.application.factory.FactoryReport.Cause;
import com.satisfactorycopilot.application.factory.FactoryReport.Progress;
import com.satisfactorycopilot.application.factory.FactoryReport.UnderusedGroup;
import com.satisfactorycopilot.application.factory.FactoryReport.UnderusedMachine;
import com.satisfactorycopilot.application.planning.PlanningUseCase;
import com.satisfactorycopilot.application.tools.CopilotTools;
import com.satisfactorycopilot.application.tools.ToolCatalog;
import com.satisfactorycopilot.application.tools.ToolDefinition;
import com.satisfactorycopilot.application.tools.ToolOutcome;
import com.satisfactorycopilot.solver.ProductionPlanner;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class AssistantToolsTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String RESIDUE = "Desc_HeavyOilResidue_C";

    private final CatalogSource source = FixtureCatalog.catalogSource();
    private final CopilotTools tools = new CopilotTools(source, new CatalogQueries(source, Map.of()),
            new PlanningUseCase(source, new ProductionPlanner()));
    private final List<ToolDefinition> mcp = ToolCatalog.all(tools);

    private static ToolDefinition named(List<ToolDefinition> definitions, String name) {
        return definitions.stream().filter(definition -> definition.name().equals(name)).findFirst().orElseThrow();
    }

    private ToolDefinition tool(String name) {
        return named(AssistantTools.forSave(tools, SampleReport.report()), name);
    }

    private ToolOutcome call(FactoryReport report, String name, Map<String, Object> args) {
        return named(AssistantTools.forSave(tools, report), name).handler().apply(args);
    }

    private static Map<String, Object> residue(double rate) {
        return Map.of("targets", List.of(Map.of("itemId", RESIDUE, "ratePerMinute", rate)));
    }

    private static FactoryReport withProgress(List<String> schematics) {
        return SampleReport.report(new Progress(schematics, 5, 1, 1, 0, List.of()));
    }

    // --- Le jeu d'outils

    @Test
    void the_assistant_has_five_tools_in_a_fixed_order() {
        assertThat(AssistantTools.forSave(tools, SampleReport.report())).extracting(ToolDefinition::name)
                .containsExactly("search_items", "list_alternate_recipes", "list_mam_research", "plan_production",
                        "factory_machines");
    }

    @Test
    void search_items_is_the_shared_definition_unchanged() {
        assertThat(tool("search_items")).usingRecursiveComparison().ignoringFields("handler")
                .isEqualTo(named(mcp, "search_items"));
        assertThat(call(SampleReport.report(), "search_items", Map.of("query", "plastique")))
                .isEqualTo(tools.searchItems(Map.of("query", "plastique")));
    }

    @Test
    void the_lists_keep_their_schemas_and_say_nothing_about_ids_the_assistant_cannot_pass() {
        for (String name : List.of("list_alternate_recipes", "list_mam_research")) {
            ToolDefinition variant = tool(name);

            assertThat(variant.inputSchema()).isEqualTo(named(mcp, name).inputSchema());
            assertThat(variant.outputSchema()).isEqualTo(named(mcp, name).outputSchema());
            assertThat(variant.title()).isEqualTo(named(mcp, name).title());
            assertThat(variant.description()).isNotEqualTo(named(mcp, name).description())
                    .doesNotContain("mamResearchIds").doesNotContain("alternateRecipeIds");
        }
    }

    @Test
    void the_list_tools_answer_like_the_shared_ones() {
        assertThat(call(SampleReport.report(), "list_alternate_recipes", Map.of()))
                .isEqualTo(tools.listAlternateRecipes(Map.of()));
        assertThat(call(SampleReport.report(), "list_mam_research", Map.of()))
                .isEqualTo(tools.listMamResearch(Map.of()));
    }

    // --- plan_production, la variante

    @Test
    void the_plan_schema_only_has_targets_mode_and_resource_limits() {
        JsonNode input = JSON.readTree(tool("plan_production").inputSchema());

        assertThat(input.path("properties").propertyNames()).containsExactly("targets", "mode", "resourceLimits");
        assertThat(input.path("required")).extracting(JsonNode::asString).containsExactly("targets");
        assertThat(input.path("additionalProperties").asBoolean(true)).isFalse();
        assertThat(tool("plan_production").inputSchema()).doesNotContain("tier").doesNotContain("mamResearchIds")
                .doesNotContain("alternateRecipeIds");
        assertThat(tool("plan_production").outputSchema()).isEqualTo(named(mcp, "plan_production").outputSchema());
    }

    @Test
    void the_plan_description_says_the_progression_is_the_players_and_names_no_argument_to_pass() {
        assertThat(tool("plan_production").description()).contains("progression")
                .doesNotContain("mamResearchIds").doesNotContain("alternateRecipeIds");
    }

    @Test
    void a_tier_sent_anyway_is_refused_as_an_unknown_argument() {
        ToolOutcome outcome = call(SampleReport.report(), "plan_production",
                Map.of("targets", residue(20).get("targets"), "tier", 9));

        assertThat(outcome.error()).isTrue();
        assertThat(outcome.text()).contains("- tier : argument inconnu");
    }

    @Test
    void the_progression_of_the_report_is_imposed_on_the_plan() {
        ToolOutcome without = call(withProgress(List.of()), "plan_production", residue(20));
        ToolOutcome with = call(withProgress(List.of("Schematic_5-1_C")), "plan_production", residue(20));

        assertThat(without.error()).isTrue();
        assertThat(with.error()).isFalse();
        assertThat(with.structured()).containsEntry("status", "OPTIMAL");
    }

    @Test
    void a_failed_plan_never_asks_for_mam_research_ids() {
        ToolOutcome outcome = call(withProgress(List.of("Schematic_5-1_C")), "plan_production",
                Map.of("targets", List.of(Map.of("itemId", "Desc_LiquidFuel_C", "ratePerMinute", 10))));

        assertThat(outcome.error()).isTrue();
        assertThat(outcome.text()).contains("Recherches du MAM qui débloqueraient la cible (pas encore faites)")
                .doesNotContain("mamResearchIds");
    }

    // --- factory_machines

    /** Le rapport d'exemple dont le premier groupe a {@code count} machines, de la moins à la plus productive. */
    private static FactoryReport withBigGroup(int count) {
        FactoryReport report = SampleReport.report();
        List<UnderusedMachine> machines = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            machines.add(SampleReport.machine(0.001 * i, 1, Cause.OUTPUT_BLOCKED, null));
        }
        UnderusedGroup first = report.underused().getFirst();
        List<UnderusedGroup> groups = new ArrayList<>(report.underused());
        groups.set(0, new UnderusedGroup(first.recipeId(), first.recipeName(), first.machineId(), first.machineName(),
                first.resourceItemId(), first.lostItemId(), first.lostPerMinute(), count, machines));
        return new FactoryReport(report.balance(), groups, report.extractors(), report.power(), report.unmeasured(),
                report.progress(), report.ignored());
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> machinesOf(ToolOutcome outcome) {
        return (List<Map<String, Object>>) outcome.structured().get("machines");
    }

    @Test
    void factory_machines_takes_a_group_number_and_requires_it() {
        JsonNode input = JSON.readTree(tool("factory_machines").inputSchema());

        assertThat(input.path("properties").propertyNames()).containsExactly("group");
        assertThat(input.path("properties").path("group").path("type").asString()).isEqualTo("string");
        assertThat(input.path("required")).extracting(JsonNode::asString).containsExactly("group");
        assertThat(input.path("additionalProperties").asBoolean(true)).isFalse();
        assertThat(tool("factory_machines").description()).isNotBlank();
        assertThat(JSON.readTree(tool("factory_machines").outputSchema()).path("type").asString())
                .isEqualTo("object");
    }

    @Test
    void factory_machines_gives_the_machines_of_a_group_with_productivity_clock_cause_and_metres() {
        ToolOutcome outcome = call(SampleReport.report(), "factory_machines", Map.of("group", "G1"));

        assertThat(outcome.error()).isFalse();
        assertThat(outcome.structured()).containsEntry("group", "G1").containsEntry("machine", "Raffinerie")
                .containsEntry("recipe", "Plastique").containsEntry("total", 3);
        assertThat(machinesOf(outcome)).containsExactly(
                Map.of("productivity", 0.2, "clock", 1.0, "cause", "INPUT_MISSING", "causeItem", "Desc_Rubber_C",
                        "x", 1235L, "y", -988L, "z", 43L),
                Map.of("productivity", 0.3, "clock", 1.5, "cause", "INPUT_MISSING", "causeItem", "Desc_Rubber_C",
                        "x", 1235L, "y", -988L, "z", 43L),
                Map.of("productivity", 0.5, "clock", 1.0, "cause", "OUTPUT_BLOCKED", "x", 1235L, "y", -988L,
                        "z", 43L));
        assertThat(outcome.text()).startsWith("{").contains("\"group\":\"G1\"");
    }

    @Test
    void an_extractor_group_names_its_resource_and_has_no_cause_to_give() {
        ToolOutcome outcome = call(SampleReport.report(), "factory_machines", Map.of("group", "G2"));

        assertThat(outcome.structured()).containsEntry("machine", "Foreuse Mk.1").containsEntry("recipe", null)
                .containsEntry("resource", "Desc_OreIron_C");
        assertThat(machinesOf(outcome).getFirst()).containsEntry("cause", null);
    }

    @Test
    void a_group_has_the_number_the_digest_gave_it() {
        String digest = FactoryDigest.of(SampleReport.report(), SampleReport.ITEM_NAME);
        FactoryReport report = SampleReport.report();

        for (int i = 0; i < report.underused().size(); i++) {
            String group = "G" + (i + 1);
            ToolOutcome outcome = call(report, "factory_machines", Map.of("group", group));

            assertThat(digest).contains("| " + group + " | " + outcome.structured().get("machine") + " |");
            assertThat(outcome.structured()).containsEntry("total", report.underused().get(i).count());
        }
    }

    @Test
    void factory_machines_gives_fifty_machines_at_most_and_the_total() {
        ToolOutcome outcome = call(withBigGroup(120), "factory_machines", Map.of("group", "G1"));

        assertThat(outcome.structured()).containsEntry("total", 120);
        assertThat(machinesOf(outcome)).hasSize(50);
        assertThat(machinesOf(outcome).getFirst()).containsEntry("productivity", 0.0);
        assertThat(machinesOf(outcome).getLast()).containsEntry("productivity", 0.049);
    }

    @Test
    void factory_machines_gives_exactly_fifty_without_cutting() {
        assertThat(machinesOf(call(withBigGroup(50), "factory_machines", Map.of("group", "G1")))).hasSize(50);
    }

    @Test
    void the_group_number_is_read_without_regard_to_case_or_spaces() {
        assertThat(call(SampleReport.report(), "factory_machines", Map.of("group", " g3 ")).structured())
                .containsEntry("group", "G3");
    }

    @Test
    void an_unknown_group_is_an_error_that_lists_the_valid_ones() {
        for (String group : List.of("G4", "G0", "G", "3", "Raffinerie", "G-1", "G99999999999")) {
            ToolOutcome outcome = call(SampleReport.report(), "factory_machines", Map.of("group", group));

            assertThat(outcome.error()).as(group).isTrue();
            assertThat(outcome.text()).as(group).contains("Groupe inconnu").contains("G1 à G3");
        }
    }

    @Test
    void with_no_group_at_all_the_error_says_so() {
        ToolOutcome outcome = call(SampleReport.empty(), "factory_machines", Map.of("group", "G1"));

        assertThat(outcome.error()).isTrue();
        assertThat(outcome.text()).contains("Groupe inconnu").contains("aucune machine sous-utilisée");
    }

    @Test
    void factory_machines_refuses_a_missing_group_a_wrong_type_and_unknown_arguments() {
        assertThat(call(SampleReport.report(), "factory_machines", Map.of()).text())
                .isEqualTo("Requête invalide :" + (char) 10 + "- group : est obligatoire");
        assertThat(call(SampleReport.report(), "factory_machines", Map.of("group", 1)).text())
                .contains("- group : doit être une chaîne");
        ToolOutcome outcome = call(SampleReport.report(), "factory_machines", Map.of("group", "G1", "limit", 5));
        assertThat(outcome.error()).isTrue();
        assertThat(outcome.text()).contains("- limit : argument inconnu");
    }
}
