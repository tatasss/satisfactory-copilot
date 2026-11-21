package com.satisfactorycopilot.solver;

import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.domain.Progression;
import com.satisfactorycopilot.domain.Rate;
import com.satisfactorycopilot.domain.SchematicId;
import com.satisfactorycopilot.domain.SchematicType;
import com.satisfactorycopilot.gamedata.DocsCatalogLoader;
import com.satisfactorycopilot.gamedata.MapMaxima;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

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

    @Test
    void plans_lexicographically_with_every_alternate_recipe() {
        // T2 (L-04) : avec les 109 alternatives, les égalités abondent ; trois niveaux les départagent, et deux
        // appels donnent exactement le même plan.
        Path docs = Path.of(System.getenv("SATISFACTORY_DOCS_DIR"));
        GameCatalog catalog = DocsCatalogLoader.load(docs.resolve("en-US.json"), docs.resolve("fr.json"));
        Set<SchematicId> unlocked = new HashSet<>(Progression.upToTier(catalog, 9).unlocked());
        catalog.schematics().stream().filter(s -> s.type() == SchematicType.ALTERNATE).forEach(s -> unlocked.add(s.id()));
        PlanRequest request = PlanRequest.of(Map.of(ItemId.of("Desc_Computer_C"), Rate.perMinute(10)),
                new Progression(unlocked), MapMaxima.load())
                .withCriteria(Criterion.WEIGHTED_RESOURCES, Criterion.POWER, Criterion.MACHINES);

        PlanResult first = new ProductionPlanner().plan(catalog, request);
        PlanResult second = new ProductionPlanner().plan(catalog, request);

        assertThat(first).isInstanceOfSatisfying(Plan.class, plan -> {
            assertThat(PlanVerifier.verify(catalog, request, plan)).isEmpty();
            assertThat(plan.objectives()).extracting(Objective::level)
                    .containsExactly(Criterion.WEIGHTED_RESOURCES, Criterion.POWER, Criterion.MACHINES);
            assertThat(plan.recipes()).anyMatch(u -> u.recipe().alternate());
        });
        assertThat(second).isEqualTo(first);
    }

    @Test
    void the_maximum_does_not_depend_on_the_scale_of_the_proportions() {
        // T3 : sans normalisation du LP de λ, une proportion de 10⁶ donnait λ = 0 (aucun goulot) et 10⁵ dérivait de 0,2 %.
        Path docs = Path.of(System.getenv("SATISFACTORY_DOCS_DIR"));
        GameCatalog catalog = DocsCatalogLoader.load(docs.resolve("en-US.json"), docs.resolve("fr.json"));
        Set<SchematicId> unlocked = new HashSet<>(Progression.upToTier(catalog, 9).unlocked());
        catalog.schematics().stream().filter(s -> s.type() == SchematicType.ALTERNATE).forEach(s -> unlocked.add(s.id()));
        ItemId part = ItemId.of("Desc_SpaceElevatorPart_5_C");
        double reference = 0;
        for (double proportion : new double[] {1, 1e3, 1e6}) {
            PlanRequest request = PlanRequest.of(Map.of(part, Rate.perMinute(proportion)), new Progression(unlocked),
                    MapMaxima.load()).withMode(PlanMode.MAXIMISE);

            Plan plan = (Plan) new ProductionPlanner().plan(catalog, request);

            double maximum = plan.scale() * proportion;
            if (proportion == 1) {
                reference = maximum;
            }
            assertThat(maximum).as("proportion %s", proportion).isCloseTo(reference, within(1e-6 * reference));
            assertThat(plan.bottlenecks()).isNotEmpty();
        }
        // Mode fixe à 10⁶/min : infaisable, plan partiel au même maximum, vérifié.
        PlanRequest fixed = PlanRequest.of(Map.of(part, Rate.perMinute(1e6)), new Progression(unlocked), MapMaxima.load());
        Infeasible infeasible = (Infeasible) new ProductionPlanner().plan(catalog, fixed);
        assertThat(infeasible.lambda() * 1e6).isCloseTo(reference, within(1e-6 * reference));
        assertThat(PlanVerifier.verify(catalog, fixed, infeasible.partial().orElseThrow())).isEmpty();
    }

    @Test
    void targets_of_very_different_magnitudes_fall_back_to_a_lower_fraction() {
        // Revue finale : λ* surestimé (cibles de 8e7 et 1e-3 : le coefficient de la petite, ≈ 1e-11, passe pour nul), le
        // plan à λ* × (1 − 1e-6) était infaisable et levait une IllegalStateException. Désormais, repli par paliers, puis
        // λ = 0 avec un goulot nommé si aucun palier n'aboutit (ici, au palier 9 : un sous-produit interdit).
        // Limite : la mutation « un seul palier » n'est pas distinguée (aucun cas connu où un palier plus bas aboutit).
        Path docs = Path.of(System.getenv("SATISFACTORY_DOCS_DIR"));
        GameCatalog catalog = DocsCatalogLoader.load(docs.resolve("en-US.json"), docs.resolve("fr.json"));
        Set<SchematicId> unlocked = new HashSet<>(Progression.upToTier(catalog, 9).unlocked());
        catalog.schematics().stream().filter(s -> s.type() == SchematicType.ALTERNATE).forEach(s -> unlocked.add(s.id()));
        Map<ItemId, Rate> targets = new java.util.LinkedHashMap<>();
        targets.put(ItemId.of("Desc_CopperSheet_C"), Rate.perMinute(200_000));
        targets.put(ItemId.of("Desc_PolymerResin_C"), Rate.perMinute(8e7));
        targets.put(ItemId.of("Desc_NitricAcid_C"), Rate.perMinute(0.001));
        for (Progression progression : java.util.List.of(Progression.upToTier(catalog, 9), new Progression(unlocked))) {
            PlanRequest request = PlanRequest.of(targets, progression, MapMaxima.load())
                    .withPowerBasis(PowerBasis.MIN);

            Infeasible infeasible = (Infeasible) new ProductionPlanner().plan(catalog, request);

            assertThat(infeasible.reason()).isEqualTo(Infeasible.Reason.LP_INFEASIBLE);
            assertThat(infeasible.bottlenecks()).isNotEmpty();
            infeasible.partial().ifPresent(p -> assertThat(PlanVerifier.verify(catalog, request, p)).isEmpty());
        }
    }

    @Test
    void leaves_no_dust_whatever_the_order_of_the_criteria() {
        // Revue de T2 : l'ordre [POWER, WR] laissait des fractions infimes de recettes (ex. 3,6e-5 × la plus grande).
        Path docs = Path.of(System.getenv("SATISFACTORY_DOCS_DIR"));
        GameCatalog catalog = DocsCatalogLoader.load(docs.resolve("en-US.json"), docs.resolve("fr.json"));
        Set<SchematicId> unlocked = new HashSet<>(Progression.upToTier(catalog, 9).unlocked());
        catalog.schematics().stream().filter(s -> s.type() == SchematicType.ALTERNATE).forEach(s -> unlocked.add(s.id()));
        // Et les solutions dégénérées où la poussière tient dans les bornes figées (Steel Plate, Turbo Fuel).
        Map<String, Criterion[]> cases = new java.util.LinkedHashMap<>();
        cases.put("Desc_ComputerSuper_C", new Criterion[] {Criterion.POWER, Criterion.WEIGHTED_RESOURCES});
        cases.put("Desc_ModularFrameHeavy_C", new Criterion[] {Criterion.POWER, Criterion.WEIGHTED_RESOURCES});
        cases.put("Desc_Plastic_C", new Criterion[] {Criterion.POWER, Criterion.WEIGHTED_RESOURCES});
        cases.put("Desc_SteelPlate_C", new Criterion[] {Criterion.WEIGHTED_RESOURCES, Criterion.POWER, Criterion.MACHINES});
        cases.put("Desc_TurboFuel_C", new Criterion[] {Criterion.MACHINES, Criterion.WEIGHTED_RESOURCES, Criterion.POWER});
        for (Map.Entry<String, Criterion[]> c : cases.entrySet()) {
            String target = c.getKey();
            PlanRequest request = PlanRequest.of(Map.of(ItemId.of(target), Rate.perMinute(10)), new Progression(unlocked),
                    MapMaxima.load()).withCriteria(c.getValue());

            Plan plan = (Plan) new ProductionPlanner().plan(catalog, request);

            double largest = plan.recipes().stream().mapToDouble(RecipeUsage::machines).max().orElseThrow();
            assertThat(plan.recipes()).as(target).allMatch(u -> u.machines() >= 1e-4 * largest);
        }
    }
}
