package com.satisfactorycopilot.application.planning;

import com.satisfactorycopilot.application.FixtureCatalog;
import com.satisfactorycopilot.application.catalog.CatalogQueries;
import com.satisfactorycopilot.application.catalog.CatalogSource;
import com.satisfactorycopilot.application.catalog.DocsDirectoryCatalogSource;
import com.satisfactorycopilot.application.catalog.MamTree;
import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.Progression;
import com.satisfactorycopilot.domain.Recipe;
import com.satisfactorycopilot.domain.RecipeId;
import com.satisfactorycopilot.domain.Schematic;
import com.satisfactorycopilot.domain.SchematicId;
import com.satisfactorycopilot.gamedata.MapMaxima;
import com.satisfactorycopilot.solver.Infeasible;
import com.satisfactorycopilot.solver.Plan;
import com.satisfactorycopilot.solver.ProductionPlanner;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Recherches du MAM sur les vraies données (D-94 à D-97), relevées sur la version du jeu du 2026-11-29 : 45 recherches
 * proposées, toutes rangées dans un arbre connu.
 */
@EnabledIfEnvironmentVariable(named = "SATISFACTORY_DOCS_DIR", matches = ".+")
class RealGameMamResearchTest {

    private static final CatalogSource SOURCE = new DocsDirectoryCatalogSource(System.getenv("SATISFACTORY_DOCS_DIR"),
            "fr", MapMaxima.load(), FixtureCatalog.SETTINGS);
    private static final PlanningUseCase USE_CASE = new PlanningUseCase(SOURCE, new ProductionPlanner());

    @Test
    void forty_five_research_are_offered_none_from_ficsmas_and_none_in_others() {
        List<CatalogQueries.MamTreeResearch> trees = new CatalogQueries(SOURCE).mamResearch();

        assertThat(trees.stream().mapToInt(tree -> tree.researches().size()).sum()).isEqualTo(45);
        assertThat(trees).extracting(CatalogQueries.MamTreeResearch::tree).doesNotContain(MamTree.OTHERS);
        assertThat(trees).flatExtracting(CatalogQueries.MamTreeResearch::researches)
                .allSatisfy(research -> assertThat(research.schematic().event()).isFalse());
    }

    @Test
    void rocket_fuel_with_only_its_own_research_names_the_two_missing_ones() {
        // Point ouvert « Pas de prérequis » : le diagnostic parlait d'une boucle (conditionné ↔ déconditionné) (D-112).
        PlanQuery query = new PlanQuery(List.of(new PlanQuery.Target("Desc_RocketFuel_C", 10.0)), null, null, null,
                null, List.of("Research_Sulfur_RocketFuel_C"));
        Infeasible infeasible = (Infeasible) USE_CASE.plan(query);

        PlanningUseCase.Explanation explanation = USE_CASE.explain(query, infeasible);

        assertThat(explanation.missingResearch()).extracting(Schematic::name)
                .containsExactly("Charbon compacté", "Turbocarburant");
        assertThat(explanation.text()).startsWith("Objectif inatteignable : il manque des recherches du MAM pour produire")
                .doesNotContain("boucle")
                .endsWith(" Coche les recherches du MAM « Charbon compacté » et « Turbocarburant »"
                        + " pour débloquer l'objectif.");
        assertThat(USE_CASE.plan(new PlanQuery(query.targets(), null, null, null, null, List.of(
                "Research_Sulfur_RocketFuel_C", "Research_Sulfur_CompactedCoal_C", "Research_Sulfur_TurboFuel_C"))))
                .isInstanceOf(Plan.class);
    }

    @Test
    void a_current_research_is_suggested_rather_than_a_discontinued_one() {
        // « Discontinued - Spiked Rebars » et « Pistolet à barres d'armature » débloquent la même recette (revue
        // Dylan Dog de D-112) : la recherche retirée du jeu n'est pas suggérée.
        PlanQuery query = new PlanQuery(List.of(new PlanQuery.Target("Desc_SpikedRebar_C", 10.0)), null, 3);
        Infeasible infeasible = (Infeasible) USE_CASE.plan(query);

        assertThat(USE_CASE.explain(query, infeasible).missingResearch()).extracting(Schematic::name)
                .containsExactly("Pistolet à barres d'armature");
    }

    private static Set<RecipeId> available(List<String> research) {
        PlanQuery query = new PlanQuery(List.of(new PlanQuery.Target("Desc_IronIngot_C", 1.0)), null, 0, null, null,
                research);
        return USE_CASE.toPlanRequest(query).availableRecipes(SOURCE.catalog()).stream().map(Recipe::id)
                .collect(Collectors.toSet());
    }

    @Test
    void the_listed_recipes_of_each_research_are_exactly_what_it_adds_to_a_plan() {
        // Deux chemins disent ce qu'une recherche débloque : la liste (MamTree.recipes) et le plan (fermeture de la
        // progression). La revue Dylan Dog a trouvé un écart entre eux (schematics accordés) : ce test les lie.
        GameCatalog catalog = SOURCE.catalog();
        Set<RecipeId> tierZero = available(List.of());
        List<Schematic> offered = catalog.schematics().stream().filter(s -> MamTree.offered(catalog, s)).toList();

        assertThat(offered).allSatisfy(research -> {
            Set<RecipeId> added = new HashSet<>(available(List.of(research.id().value())));
            added.removeAll(tierZero);
            Set<RecipeId> listed = new HashSet<>(MamTree.recipes(catalog, research));
            listed.removeAll(tierZero);
            assertThat(added).as(research.id().value()).isEqualTo(listed);
        });
    }

    @Test
    void no_offered_research_grants_another_offered_research() {
        // Sinon, cocher l'une cocherait l'autre en silence, contre « une recherche n'implique pas les autres » (D-94).
        GameCatalog catalog = SOURCE.catalog();
        Set<SchematicId> offered = catalog.schematics().stream().filter(s -> MamTree.offered(catalog, s))
                .map(Schematic::id).collect(Collectors.toSet());

        assertThat(offered).allSatisfy(id -> assertThat(catalog.closure(Progression.of(id))).extracting(Schematic::id)
                .filteredOn(offered::contains).as(id.value()).containsExactly(id));
    }

    @ParameterizedTest(name = "{0} avec {1}")
    @CsvSource(delimiter = '|', textBlock = """
            Desc_Gunpowder_C   | Research_Sulfur_1_C
            Desc_RocketFuel_C  | Research_Sulfur_RocketFuel_C, Research_Sulfur_TurboFuel_C, Research_Sulfur_CompactedCoal_C
            """)
    void a_mam_only_item_becomes_plannable_with_its_research(String item, String research) {
        List<PlanQuery.Target> target = List.of(new PlanQuery.Target(item, 10.0));

        assertThat(USE_CASE.plan(new PlanQuery(target, null, null, null, null, null)))
                .isInstanceOfSatisfying(Infeasible.class,
                        infeasible -> assertThat(infeasible.reason()).isEqualTo(Infeasible.Reason.UNREACHABLE));
        assertThat(USE_CASE.plan(new PlanQuery(target, null, null, null, null, List.of(research.split(", ")))))
                .isInstanceOf(Plan.class);
    }

    @Test
    void a_research_does_not_imply_the_ones_before_it() {
        // Le carburant de fusée demande du turbocarburant, lui-même fait de charbon compacté : hors palier, seules les
        // recherches « Turbocarburant » et « Charbon compacté » les débloquent. Cocher « Carburant de fusée » seule ne
        // suffit pas (D-94).
        PlanQuery query = new PlanQuery(List.of(new PlanQuery.Target("Desc_RocketFuel_C", 10.0)), null, null, null,
                null, List.of("Research_Sulfur_RocketFuel_C"));

        assertThat(USE_CASE.plan(query)).isInstanceOf(Infeasible.class);
    }
}
