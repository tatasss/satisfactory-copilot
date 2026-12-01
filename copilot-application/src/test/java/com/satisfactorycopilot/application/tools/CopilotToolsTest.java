package com.satisfactorycopilot.application.tools;

import com.satisfactorycopilot.application.FixtureCatalog;
import com.satisfactorycopilot.application.catalog.CatalogQueries;
import com.satisfactorycopilot.application.catalog.CatalogSource;
import com.satisfactorycopilot.application.planning.PlanningUseCase;
import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.domain.Rate;
import com.satisfactorycopilot.solver.ProductionPlanner;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class CopilotToolsTest {

    private static final String OIL = "Desc_LiquidOil_C";
    private static final String RESIDUE = "Desc_HeavyOilResidue_C";

    private final CatalogSource source = FixtureCatalog.catalogSource();
    private final CopilotTools tools = tools(source);

    private static CopilotTools tools(CatalogSource source) {
        return new CopilotTools(source, new CatalogQueries(source, Map.of(ItemId.of("Desc_Rubber_C"), "Rubber")),
                new PlanningUseCase(source, new ProductionPlanner()));
    }

    private static Map<String, Object> target(String item, double rate) {
        return Map.of("itemId", item, "ratePerMinute", rate);
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> list(Map<String, Object> map, String key) {
        return (List<Map<String, Object>>) map.get(key);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Map<String, Object> map, String key) {
        return (Map<String, Object>) map.get(key);
    }

    @Test
    void search_items_returns_ids_both_names_and_whether_a_limit_applies() {
        ToolOutcome outcome = tools.searchItems(Map.of("query", "caoutchouc"));

        assertThat(outcome.error()).isFalse();
        assertThat(list(outcome.structured(), "items")).containsExactly(Map.of(
                "id", "Desc_Rubber_C", "name", "Caoutchouc", "englishName", "Rubber", "form", "SOLID",
                "rawResource", false, "limitable", false));
    }

    @Test
    void search_items_reports_a_short_query_as_an_error_the_model_can_fix() {
        ToolOutcome outcome = tools.searchItems(Map.of("query", "c"));

        assertThat(outcome.error()).isTrue();
        assertThat(outcome.text()).isEqualTo("Requête invalide :\n- query : doit contenir au moins 2 lettres ou chiffres, reçu « c »");
    }

    @Test
    void a_stack_overflow_in_a_tool_answers_an_internal_error_and_keeps_the_server_alive() {
        ToolOutcome outcome = CopilotTools.guarded(() -> {
            throw new StackOverflowError();
        });

        assertThat(outcome.error()).isTrue();
        assertThat(outcome.text()).isEqualTo("Erreur interne du serveur.");
    }

    @Test
    void an_out_of_memory_error_in_a_tool_answers_an_internal_error() {
        ToolOutcome outcome = CopilotTools.guarded(() -> {
            throw new OutOfMemoryError("Java heap space");
        });

        assertThat(outcome.error()).isTrue();
        assertThat(outcome.text()).isEqualTo("Erreur interne du serveur.");
    }

    @Test
    void search_items_accepts_a_limit() {
        assertThat(list(tools.searchItems(Map.of("query", "petrole", "limit", 1)).structured(), "items")).hasSize(1);
    }

    @Test
    void alternate_recipes_can_be_filtered_on_a_product() {
        ToolOutcome outcome = tools.listAlternateRecipes(Map.of("itemId", "Desc_Plastic_C"));

        Map<String, Object> recipe = list(outcome.structured(), "recipes").getFirst();
        assertThat(recipe).containsEntry("id", "Recipe_Alternate_Plastic_1_C")
                .containsEntry("name", "Plastique recyclé (alternative)");
        assertThat(map(recipe, "machine")).containsKeys("id", "name");
        assertThat(list(recipe, "products")).extracting(p -> p.get("id")).contains("Desc_Plastic_C");
        assertThat(list(tools.listAlternateRecipes(Map.of()).structured(), "recipes")).hasSize(1);
    }

    @Test
    void a_fixed_plan_lists_its_steps_resources_and_summary() {
        ToolOutcome outcome = tools.planProduction(Map.of("targets", List.of(target(RESIDUE, 20))));

        Map<String, Object> plan = outcome.structured();
        assertThat(outcome.error()).isFalse();
        assertThat(plan).containsEntry("status", "OPTIMAL").containsEntry("mode", "FIXED").containsEntry("scale", 1.0);
        assertThat(list(plan, "targets")).containsExactly(Map.of("id", RESIDUE, "name", "Résidus de pétrole lourd",
                "ratePerMinute", 20.0));
        Map<String, Object> step = list(plan, "steps").getFirst();
        assertThat(step).containsKeys("recipe", "machine", "machines", "proposal", "inputs", "outputs");
        assertThat(map(step, "proposal")).containsKeys("count", "clockPercent");
        Map<String, Object> oil = list(plan, "rawResources").getFirst();
        assertThat(oil).containsEntry("id", OIL)
                .containsEntry("limitPerMinute", source.mapMaxima().get(ItemId.of(OIL)).perMinute());
        assertThat(map(plan, "summary")).containsKeys("powerMW", "machines", "machinesAtProposal",
                "sinkPointsPerMinute");
        assertThat(outcome.text()).startsWith("{").contains("\"status\":\"OPTIMAL\"");
    }

    @Test
    void maximising_under_a_limit_reports_the_reached_rates_and_the_bottleneck() {
        ToolOutcome outcome = tools.planProduction(Map.of("targets", List.of(target(RESIDUE, 1)), "mode", "MAXIMISE",
                "resourceLimits", List.of(Map.of("itemId", OIL, "ratePerMinute", 300))));

        Map<String, Object> plan = outcome.structured();
        assertThat(plan).containsEntry("status", "OPTIMAL").containsEntry("mode", "MAXIMISE");
        assertThat((double) plan.get("scale")).isGreaterThan(1);
        assertThat((double) list(plan, "targets").getFirst().get("ratePerMinute")).isEqualTo(plan.get("scale"));
        assertThat(list(plan, "bottlenecks")).containsExactly(Map.of("kind", "CAP", "id", OIL, "name", "Pétrole brut"));
        assertThat(list(plan, "rawResources").getFirst()).containsEntry("limitPerMinute", 300.0);
    }

    @Test
    void a_fixed_target_beyond_the_limits_is_a_partial_plan_with_its_explanation() {
        ToolOutcome outcome = tools.planProduction(Map.of("targets", List.of(target(RESIDUE, 20)),
                "resourceLimits", List.of(Map.of("itemId", OIL, "ratePerMinute", 1))));

        assertThat(outcome.error()).isFalse();
        assertThat(outcome.structured()).containsEntry("status", "PARTIAL");
        assertThat((String) outcome.structured().get("message")).startsWith("Objectif atteignable à");
        assertThat((double) outcome.structured().get("scale")).isCloseTo(0.5, within(0.5));
    }

    @Test
    void nothing_producible_is_an_error_with_the_french_explanation() {
        ToolOutcome outcome = tools.planProduction(Map.of("targets", List.of(target(RESIDUE, 20)),
                "resourceLimits", List.of(Map.of("itemId", OIL, "ratePerMinute", 0))));

        assertThat(outcome.error()).isTrue();
        assertThat(outcome.text()).startsWith("Plan impossible : Objectif inatteignable");
    }

    @Test
    void a_target_locked_by_mam_research_names_the_research_and_its_id() {
        ToolOutcome outcome = tools.planProduction(Map.of("targets", List.of(target("Desc_LiquidFuel_C", 10))));

        assertThat(outcome.error()).isTrue();
        assertThat(outcome.text()).contains(" Coche la recherche du MAM « Carburant liquide » pour débloquer l'objectif.")
                .endsWith("\nmamResearchIds à ajouter : Research_Sulfur_LiquidFuel_C");
    }

    @Test
    void an_unbounded_maximisation_advises_a_fixed_rate() {
        ToolOutcome outcome = tools.planProduction(Map.of("targets", List.of(target("Desc_Water_C", 1)),
                "mode", "MAXIMISE"));

        assertThat(outcome.error()).isFalse();
        assertThat(outcome.structured()).containsEntry("status", "UNBOUNDED");
        assertThat((String) outcome.structured().get("message")).contains("Eau").contains("mode FIXED");
    }

    @Test
    void rule_violations_list_each_field() {
        ToolOutcome outcome = tools.planProduction(Map.of("targets", List.of(target(RESIDUE, 20)),
                "resourceLimits", List.of(Map.of("itemId", "Desc_Water_C", "ratePerMinute", 10))));

        assertThat(outcome.error()).isTrue();
        assertThat(outcome.text()).isEqualTo("Référence inconnue :\n- resourceLimits[0].itemId : Eau (Desc_Water_C) n'a pas de"
                + " plafond : son extraction est une recette, pas une source libre (D-09)");
    }

    @Test
    void wrong_types_and_unknown_arguments_are_reported_like_rule_violations() {
        ToolOutcome outcome = tools.planProduction(Map.of(
                "targets", List.of(Map.of("itemId", RESIDUE, "ratePerMinute", "vingt")),
                "tier", 4.5, "rate", 3));

        assertThat(outcome.error()).isTrue();
        assertThat(outcome.text()).startsWith("Requête invalide :")
                .contains("- rate : argument inconnu")
                .contains("- targets[0].ratePerMinute : doit être un nombre")
                .contains("- tier : doit être un entier");
    }

    @Test
    void an_internal_failure_is_a_generic_error() {
        CatalogSource broken = new CatalogSource() {
            @Override
            public GameCatalog catalog() {
                throw new IllegalStateException("panne");
            }

            @Override
            public Map<ItemId, Rate> mapMaxima() {
                return Map.of();
            }

            @Override
            public Locale locale() {
                return Locale.FRENCH;
            }
        };

        ToolOutcome outcome = tools(broken).planProduction(Map.of("targets", List.of(target(RESIDUE, 20))));

        assertThat(outcome.error()).isTrue();
        assertThat(outcome.text()).isEqualTo("Erreur interne du serveur.");
    }

    @Test
    void list_mam_research_gives_the_trees_their_research_and_the_recipes_it_unlocks() {
        ToolOutcome outcome = tools.listMamResearch(Map.of());

        assertThat(outcome.error()).isFalse();
        List<Map<String, Object>> trees = list(outcome.structured(), "trees");
        assertThat(trees).extracting(tree -> tree.get("name")).containsExactly("Soufre", "Mycélium");
        assertThat(list(trees.getFirst(), "researches")).containsExactly(Map.of(
                "id", "Research_Sulfur_LiquidFuel_C", "name", "Carburant liquide",
                "recipes", List.of(Map.of("id", "Recipe_LiquidFuel_C", "name", "Carburant", "alternate", false))));
    }

    @Test
    void list_mam_research_takes_no_argument() {
        ToolOutcome outcome = tools.listMamResearch(Map.of("tree", "sulfur"));

        assertThat(outcome.error()).isTrue();
        assertThat(outcome.text()).contains("tree");
    }

    @Test
    void plan_production_uses_the_recipes_of_the_checked_mam_research() {
        Map<String, Object> args = Map.of("targets", List.of(target("Desc_LiquidFuel_C", 10)),
                "mamResearchIds", List.of("Research_Sulfur_LiquidFuel_C"));

        ToolOutcome outcome = tools.planProduction(args);

        assertThat(outcome.error()).isFalse();
        assertThat(outcome.structured()).containsEntry("status", "OPTIMAL");
    }

    @Test
    void a_mam_research_that_is_not_offered_is_an_unknown_reference() {
        ToolOutcome outcome = tools.planProduction(Map.of("targets", List.of(target("Desc_LiquidFuel_C", 10)),
                "mamResearchIds", List.of("Schematic_5-1_C")));

        assertThat(outcome.error()).isTrue();
        assertThat(outcome.text()).isEqualTo("Référence inconnue :\n- mamResearchIds[0] : Schematic_5-1_C n'est pas"
                + " une recherche du MAM proposée");
    }
}
