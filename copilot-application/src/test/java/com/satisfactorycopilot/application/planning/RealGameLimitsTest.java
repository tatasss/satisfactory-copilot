package com.satisfactorycopilot.application.planning;

import com.satisfactorycopilot.application.FixtureCatalog;
import com.satisfactorycopilot.application.catalog.CatalogSource;
import com.satisfactorycopilot.application.catalog.DocsDirectoryCatalogSource;
import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.Item;
import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.domain.Recipe;
import com.satisfactorycopilot.gamedata.MapMaxima;
import com.satisfactorycopilot.solver.Infeasible;
import com.satisfactorycopilot.solver.PlanResult;
import com.satisfactorycopilot.solver.ProductionPlanner;
import com.satisfactorycopilot.solver.Unbounded;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * Sur les vraies données, des plafonds au maximum permis (1e6, D-75) donnent un plan ou un résultat métier, jamais
 * l'exception du vérificateur : à 1e9, ces cinq items en MAXIMISE et ces objectifs fixés finissaient en 500 (revue
 * Dylan Dog de D-71). Le balayage de tous les items le vérifie au-delà de ces huit cas.
 */
@EnabledIfEnvironmentVariable(named = "SATISFACTORY_DOCS_DIR", matches = ".+")
class RealGameLimitsTest {

    private static final CatalogSource SOURCE = new DocsDirectoryCatalogSource(System.getenv("SATISFACTORY_DOCS_DIR"),
            "fr", MapMaxima.load(), FixtureCatalog.SETTINGS);
    private static final PlanningUseCase USE_CASE = new PlanningUseCase(SOURCE, new ProductionPlanner());

    private static List<PlanQuery.Limit> everySourceAt(double rate) {
        return SOURCE.catalog().freeSources().stream().map(Item::id)
                .map(id -> new PlanQuery.Limit(id.value(), rate)).toList();
    }

    @ParameterizedTest(name = "{0} en {1} à {2} /min")
    @CsvSource(textBlock = """
            Desc_SpaceElevatorPart_5_C,     MAXIMISE, 1
            Desc_SpaceElevatorPart_7_C,     MAXIMISE, 1
            Desc_SpaceElevatorPart_10_C,    MAXIMISE, 1
            Desc_PressureConversionCube_C,  MAXIMISE, 1
            Desc_UraniumCell_C,             MAXIMISE, 1
            Desc_SpaceElevatorPart_7_C,     FIXED,    1e7
            Desc_Plastic_C,                 FIXED,    1e9
            Desc_CopperSheet_C,             FIXED,    1e9
            """)
    void limits_at_the_maximum_never_break_the_solver_verification(String item, String mode, double rate) {
        PlanQuery query = new PlanQuery(List.of(new PlanQuery.Target(item, rate)), null, null, mode,
                everySourceAt(PlanQueryValidator.MAX_LIMIT));

        assertThatCode(() -> USE_CASE.plan(query)).doesNotThrowAnyException();
    }

    @ParameterizedTest(name = "chaque item en {0}")
    @ValueSource(strings = {"MAXIMISE", "FIXED"})
    void every_item_with_every_source_at_the_maximum_gives_a_business_result(String mode) {
        // Lot F de docs/conclude-open-points : la marge de D-75 n'était vérifiée que sur les huit cas ci-dessus. Palier 9
        // et toutes les alternatives, 143 items produits par une recette, 1,6 s pour les deux modes (2026-11-29).
        GameCatalog catalog = SOURCE.catalog();
        List<String> alternates = catalog.recipes().stream().filter(Recipe::alternate).map(r -> r.id().value()).toList();
        Set<ItemId> free = catalog.freeSources().stream().map(Item::id).collect(Collectors.toSet());
        List<ItemId> items = catalog.items().stream().map(Item::id).filter(id -> !free.contains(id))
                .filter(id -> !catalog.recipesProducing(id).isEmpty()).toList();
        List<String> unbounded = new ArrayList<>();
        for (ItemId item : items) {
            PlanQuery query = new PlanQuery(List.of(new PlanQuery.Target(item.value(), 1.0)), alternates, 9, mode,
                    everySourceAt(PlanQueryValidator.MAX_LIMIT));

            PlanResult result = USE_CASE.plan(query);

            if (result instanceof Unbounded) {
                unbounded.add(item.value());
            }
            if (result instanceof Infeasible infeasible && infeasible.reason() == Infeasible.Reason.LP_INFEASIBLE) {
                // Charbon compacté et poudre noire : leurs recettes de base viennent du MAM ; sans lui, il ne reste que des
                // alternatives qui rejettent du carburant de fusée, un excédent interdit, nommé comme goulot.
                assertThat(infeasible.bottlenecks()).as(item.value()).isNotEmpty();
            }
        }
        // Seuls illimités : l'eau (extracteur) et la matière photonique excitée, produite à partir de rien. Aucun
        // UNBOUNDED ne conseille d'ajouter un plafond qui existe déjà.
        assertThat(unbounded).containsExactlyInAnyOrderElementsOf(
                mode.equals("MAXIMISE") ? List.of("Desc_Water_C", "Desc_QuantumEnergy_C") : List.of());
    }
}
