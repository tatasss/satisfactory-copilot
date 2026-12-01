package com.satisfactorycopilot.application.tools;

import com.satisfactorycopilot.application.FixtureCatalog;
import com.satisfactorycopilot.application.catalog.CatalogQueries;
import com.satisfactorycopilot.application.catalog.CatalogSource;
import com.satisfactorycopilot.application.planning.PlanningUseCase;
import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.Item;
import com.satisfactorycopilot.domain.ItemAmount;
import com.satisfactorycopilot.domain.ItemForm;
import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.domain.Machine;
import com.satisfactorycopilot.domain.MachineId;
import com.satisfactorycopilot.domain.PowerRange;
import com.satisfactorycopilot.domain.Rate;
import com.satisfactorycopilot.domain.Recipe;
import com.satisfactorycopilot.domain.RecipeId;
import com.satisfactorycopilot.domain.Schematic;
import com.satisfactorycopilot.domain.SchematicId;
import com.satisfactorycopilot.domain.SchematicType;
import com.satisfactorycopilot.solver.ProductionPlanner;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** La variante de {@code plan_production} de l'assistant : la progression de la sauvegarde est imposée (D-130, D-138). */
class PlanProductionWithSaveProgressTest {

    private static final String RESIDUE = "Desc_HeavyOilResidue_C";
    private static final String FUEL = "Desc_LiquidFuel_C";
    private static final String OIL_PROCESSING = "Schematic_5-1_C";

    private final CatalogSource source = FixtureCatalog.catalogSource();
    private final CopilotTools tools = new CopilotTools(source, new CatalogQueries(source, Map.of()),
            new PlanningUseCase(source, new ProductionPlanner()));

    private static Map<String, Object> target(String item, double rate) {
        return Map.of("itemId", item, "ratePerMinute", rate);
    }

    private static Map<String, Object> targets(String item, double rate) {
        return Map.of("targets", List.of(target(item, rate)));
    }

    @SuppressWarnings("unchecked")
    private static List<String> recipeIds(ToolOutcome outcome) {
        return ((List<Map<String, Object>>) outcome.structured().get("steps")).stream()
                .map(step -> (String) ((Map<String, Object>) step.get("recipe")).get("id")).toList();
    }

    @Test
    void a_target_that_needs_a_milestone_the_save_has_not_bought_is_impossible() {
        ToolOutcome outcome = tools.planProduction(targets(RESIDUE, 20), new SaveProgress(List.of(), List.of()));

        assertThat(outcome.error()).isTrue();
        assertThat(outcome.text()).startsWith("Plan impossible : Objectif inatteignable");
    }

    @Test
    void the_same_target_is_possible_once_the_save_has_bought_the_milestone() {
        ToolOutcome outcome = tools.planProduction(targets(RESIDUE, 20),
                new SaveProgress(List.of(OIL_PROCESSING), List.of()));

        assertThat(outcome.error()).isFalse();
        assertThat(outcome.structured()).containsEntry("status", "OPTIMAL");
    }

    @Test
    void the_progression_ignores_the_default_tier_of_the_other_variant() {
        // Sans progression imposée, le palier 9 par défaut rend la cible possible : ici, la sauvegarde n'a rien acheté.
        assertThat(tools.planProduction(targets(RESIDUE, 20)).error()).isFalse();
        assertThat(tools.planProduction(targets(RESIDUE, 20), new SaveProgress(List.of(), List.of())).error()).isTrue();
    }

    @Test
    void an_alternate_recipe_the_save_owns_is_used_and_one_it_does_not_own_is_not() {
        CopilotTools alternateOnly = alternateOnlyTools();
        Map<String, Object> args = targets("Desc_Plate_C", 10);

        ToolOutcome without = alternateOnly.planProduction(args, new SaveProgress(List.of(), List.of()));
        ToolOutcome with = alternateOnly.planProduction(args, new SaveProgress(List.of(), List.of("Recipe_Alt_C")));

        assertThat(without.error()).isTrue();
        assertThat(with.error()).isFalse();
        assertThat(recipeIds(with)).containsExactly("Recipe_Alt_C");
    }

    @Test
    void unknown_blank_duplicate_and_non_alternate_recipes_of_the_save_are_dropped_before_the_plan() {
        Map<String, Object> args = targets("Desc_Plate_C", 10);

        ToolOutcome outcome = alternateOnlyTools().planProduction(args, new SaveProgress(List.of(),
                List.of("Recipe_Alt_C", "Recipe_Nope_C", "", "Recipe_Alt_C", "Desc_Plate_C")));

        assertThat(outcome.error()).isFalse();
        assertThat(recipeIds(outcome)).containsExactly("Recipe_Alt_C");
    }

    @Test
    void a_recipe_of_the_catalog_that_is_not_an_alternate_is_dropped_too() {
        ToolOutcome outcome = tools.planProduction(targets(RESIDUE, 20), new SaveProgress(List.of(OIL_PROCESSING),
                List.of("Recipe_Plastic_C")));

        assertThat(outcome.error()).as(outcome.text()).isFalse();
    }

    @Test
    void blank_and_duplicate_schematics_are_dropped_and_unknown_ones_are_left_to_the_plan() {
        ToolOutcome outcome = tools.planProduction(targets(RESIDUE, 20), new SaveProgress(
                List.of(OIL_PROCESSING, "", "Schematic_Nope_C", OIL_PROCESSING, "Schematic_Nope_C", "  "),
                List.of()));

        assertThat(outcome.error()).as(outcome.text()).isFalse();
        assertThat(outcome.structured()).containsEntry("status", "OPTIMAL");
    }

    /** Catalogue écrit à la main : la seule recette de la plaque est une alternative, sans palier ni recherche. */
    private static CopilotTools alternateOnlyTools() {
        Item ore = new Item(ItemId.of("Desc_Ore_C"), "Minerai", ItemForm.SOLID, 1, true, true);
        Item plate = new Item(ItemId.of("Desc_Plate_C"), "Plaque", ItemForm.SOLID, 2, false, true);
        Machine machine = new Machine(MachineId.of("Build_Machine_C"), "Machine", 4);
        Recipe alternate = new Recipe(RecipeId.of("Recipe_Alt_C"), "Plaque alternative", machine.id(), 6,
                List.of(ItemAmount.of("Desc_Ore_C", 1)), List.of(ItemAmount.of("Desc_Plate_C", 1)), true,
                Set.of(SchematicId.of("Schematic_Alt_C")), new PowerRange(4, 4), false);
        Schematic schematic = new Schematic(SchematicId.of("Schematic_Alt_C"), "Plaque alternative",
                SchematicType.ALTERNATE, 0, Set.of(alternate.id()), Set.of(), false, false);
        GameCatalog catalog = new GameCatalog(List.of(ore, plate), List.of(machine), List.of(alternate),
                List.of(schematic));
        CatalogSource source = new CatalogSource() {
            @Override
            public GameCatalog catalog() {
                return catalog;
            }

            @Override
            public Map<ItemId, Rate> mapMaxima() {
                return Map.of(ore.id(), Rate.perMinute(1000));
            }

            @Override
            public Locale locale() {
                return Locale.FRENCH;
            }
        };
        return new CopilotTools(source, new CatalogQueries(source, Map.of()),
                new PlanningUseCase(source, new ProductionPlanner()));
    }

    @Test
    void a_failure_names_the_mam_research_that_would_unlock_the_target_without_asking_for_ids() {
        ToolOutcome outcome = tools.planProduction(targets(FUEL, 10),
                new SaveProgress(List.of(OIL_PROCESSING), List.of()));

        assertThat(outcome.error()).isTrue();
        assertThat(outcome.text())
                .contains("Objectif inatteignable : il manque une recherche du MAM pour produire Carburant.")
                .endsWith("\nRecherches du MAM qui débloqueraient la cible (pas encore faites) : Carburant liquide")
                .doesNotContain("mamResearchIds")
                .doesNotContain("Coche");
    }

    @Test
    void a_failure_without_a_research_that_helps_has_no_research_line() {
        ToolOutcome outcome = tools.planProduction(targets(RESIDUE, 20), new SaveProgress(List.of(), List.of()));

        assertThat(outcome.text()).doesNotContain("Recherches du MAM");
    }

    @Test
    void the_other_variant_still_asks_for_mam_research_ids() {
        ToolOutcome outcome = tools.planProduction(Map.of("targets", List.of(target(FUEL, 10)), "tier", 5));

        assertThat(outcome.text()).contains("mamResearchIds à ajouter : Research_Sulfur_LiquidFuel_C");
    }

    @Test
    void the_progression_arguments_are_unknown_arguments_for_the_variant() {
        Map<String, Object> args = Map.of("targets", List.of(target(RESIDUE, 20)), "tier", 9,
                "mamResearchIds", List.of(), "alternateRecipeIds", List.of(), "schematicIds", List.of());

        ToolOutcome outcome = tools.planProduction(args, new SaveProgress(List.of(OIL_PROCESSING), List.of()));

        assertThat(outcome.error()).isTrue();
        assertThat(outcome.text()).startsWith("Requête invalide :")
                .contains("- tier : argument inconnu")
                .contains("- mamResearchIds : argument inconnu")
                .contains("- alternateRecipeIds : argument inconnu")
                .contains("- schematicIds : argument inconnu");
    }

    @Test
    void mode_and_resource_limits_are_still_read() {
        ToolOutcome outcome = tools.planProduction(Map.of("targets", List.of(target(RESIDUE, 1)), "mode", "MAXIMISE",
                        "resourceLimits", List.of(Map.of("itemId", "Desc_LiquidOil_C", "ratePerMinute", 300))),
                new SaveProgress(List.of(OIL_PROCESSING), List.of()));

        assertThat(outcome.error()).isFalse();
        assertThat(outcome.structured()).containsEntry("mode", "MAXIMISE");
    }
}
