package com.satisfactorycopilot.solver;

import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.domain.Progression;
import com.satisfactorycopilot.domain.Rate;
import com.satisfactorycopilot.gamedata.DocsCatalogLoader;
import com.satisfactorycopilot.gamedata.MapMaxima;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Solveur sur les vraies données du jeu installé (S-11). Ignoré si {@code SATISFACTORY_DOCS_DIR} n'est pas défini
 * (voir {@code RealGameDataTest}).
 */
@EnabledIfEnvironmentVariable(named = "SATISFACTORY_DOCS_DIR", matches = ".+")
class RealGameSolverTest {

    @Test
    void plans_ten_computers_per_minute_up_to_tier_nine() {
        Path docs = Path.of(System.getenv("SATISFACTORY_DOCS_DIR"));
        GameCatalog catalog = DocsCatalogLoader.load(docs.resolve("en-US.json"), docs.resolve("fr.json"));
        PlanRequest request = PlanRequest.of(Map.of(ItemId.of("Desc_Computer_C"), Rate.perMinute(10)),
                Progression.upToTier(catalog, 9), MapMaxima.load());

        PlanResult first = new ProductionPlanner().plan(catalog, request);
        PlanResult second = new ProductionPlanner().plan(catalog, request);

        assertThat(first).isInstanceOfSatisfying(Plan.class, plan -> {
            assertThat(PlanVerifier.verify(catalog, request, plan)).isEmpty();
            assertThat(plan.recipes()).anyMatch(u -> u.recipe().id().value().equals("Recipe_Computer_C"));
        });
        // Reproductibilité (R-03) : même demande, même plan, à l'égalité exacte près.
        assertThat(second).isEqualTo(first);
    }
}
