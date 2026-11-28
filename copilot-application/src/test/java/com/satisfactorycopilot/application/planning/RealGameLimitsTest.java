package com.satisfactorycopilot.application.planning;

import com.satisfactorycopilot.application.FixtureCatalog;
import com.satisfactorycopilot.application.catalog.CatalogSource;
import com.satisfactorycopilot.application.catalog.DocsDirectoryCatalogSource;
import com.satisfactorycopilot.domain.Item;
import com.satisfactorycopilot.gamedata.MapMaxima;
import com.satisfactorycopilot.solver.ProductionPlanner;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * Sur les vraies données, des plafonds au maximum permis (1e6, D-75) donnent un plan ou un résultat métier, jamais
 * l'exception du vérificateur : à 1e9, ces cinq items en MAXIMISE et ces objectifs fixés finissaient en 500 (revue
 * Dylan Dog de D-71).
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
}
