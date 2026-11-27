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

    @Test
    void the_scale_ladder_steps_down_when_a_later_level_breaks_down_numerically() {
        // T7 (E-01) : cibles de 10⁷ et 10⁻³ ; aux paliers λ* × (1 − 1e-6) et (1 − 1e-4), le niveau POWER restait
        // infaisable même sans presolve, et l'exception sortait de l'échelle au lieu d'essayer le palier suivant.
        Path docs = Path.of(System.getenv("SATISFACTORY_DOCS_DIR"));
        GameCatalog catalog = DocsCatalogLoader.load(docs.resolve("en-US.json"), docs.resolve("fr.json"));
        Set<SchematicId> unlocked = new HashSet<>(Progression.upToTier(catalog, 9).unlocked());
        catalog.schematics().stream().filter(s -> s.type() == SchematicType.ALTERNATE).forEach(s -> unlocked.add(s.id()));
        Map<ItemId, Rate> targets = new java.util.LinkedHashMap<>();
        targets.put(ItemId.of("Desc_AluminaSolution_C"), Rate.perMinute(1e7));
        targets.put(ItemId.of("Desc_PackagedNitrogenGas_C"), Rate.perMinute(1e-3));
        PlanRequest request = PlanRequest.of(targets, new Progression(unlocked), MapMaxima.load())
                .withCriteria(Criterion.MACHINES, Criterion.POWER).withPowerBasis(PowerBasis.AVERAGE);
        // λ* de référence : la même demande en base MIN, où le premier palier aboutit.
        double best = ((Infeasible) new ProductionPlanner().plan(catalog, request.withPowerBasis(PowerBasis.MIN))).lambda();

        Infeasible infeasible = (Infeasible) new ProductionPlanner().plan(catalog, request);

        assertThat(infeasible.reason()).isEqualTo(Infeasible.Reason.LP_INFEASIBLE);
        assertThat(infeasible.lambda()).isBetween(0.98 * best, best);
        assertThat(PlanVerifier.verify(catalog, request, infeasible.partial().orElseThrow())).isEmpty();
    }

    @Test
    void a_fixed_scale_lp_wrongly_unbounded_is_solved_again_without_the_unit_bound() {
        // T8 (U-01) : avec la borne λ ≤ 1, ojAlgo rendait UNBOUNDED et le mode fixe levait une IllegalStateException ;
        // le mode maximiser, sans cette borne, trouve λ et le goulot. Le mode fixe doit annoncer les mêmes.
        Path docs = Path.of(System.getenv("SATISFACTORY_DOCS_DIR"));
        GameCatalog catalog = DocsCatalogLoader.load(docs.resolve("en-US.json"), docs.resolve("fr.json"));
        Set<SchematicId> unlocked = new HashSet<>(Progression.upToTier(catalog, 9).unlocked());
        catalog.schematics().stream().filter(s -> s.type() == SchematicType.ALTERNATE).forEach(s -> unlocked.add(s.id()));
        Map<ItemId, Rate> targets = new java.util.LinkedHashMap<>();
        targets.put(ItemId.of("Desc_LiquidTurboFuel_C"), Rate.perMinute(9e7));
        targets.put(ItemId.of("Desc_SpaceElevatorPart_9_C"), Rate.perMinute(0.5));
        PlanRequest request = PlanRequest.of(targets, new Progression(unlocked), MapMaxima.load())
                .withCriteria(Criterion.POWER).withPowerBasis(PowerBasis.MAX).withFreezeTolerance(0.01);
        Plan maximised = (Plan) new ProductionPlanner().plan(catalog, request.withMode(PlanMode.MAXIMISE));
        // Sentinelle (revue de T8) : le faux UNBOUNDED d'ojAlgo 58 est bien là, donc la reprise est exercée. Si une
        // mise à jour d'ojAlgo le supprime, ce test le signale au lieu de passer sans plus rien couvrir.
        LpModel capped = LpModel.maxScale(catalog, request, catalog.availableRecipes(request.progression()),
                catalog.freeSources(), catalog.freeSources().stream().map(com.satisfactorycopilot.domain.Item::id)
                        .collect(java.util.stream.Collectors.toSet()));
        assertThat(capped.maximiseScale().getState()).isEqualTo(org.ojalgo.optimisation.Optimisation.State.UNBOUNDED);

        PlanResult result = new ProductionPlanner().plan(catalog, request);

        assertThat(result).isInstanceOfSatisfying(Infeasible.class, infeasible -> {
            assertThat(infeasible.reason()).isEqualTo(Infeasible.Reason.LP_INFEASIBLE);
            assertThat(infeasible.lambda()).isCloseTo(maximised.scale(), within(1e-6 * maximised.scale()));
            assertThat(infeasible.bottlenecks()).isEqualTo(maximised.bottlenecks())
                    .contains(new Bottleneck(Bottleneck.Kind.CAP, ItemId.of("Desc_LiquidOil_C")));
            assertThat(PlanVerifier.verify(catalog, request, infeasible.partial().orElseThrow())).isEmpty();
        });
    }

    @Test
    void a_tiny_target_survives_the_presolve_fixing_its_last_recipe() {
        // T6 (Q-01) : 0,001 cristal de quartz/min. Le presolve d'ojAlgo fixait la seule recette restante au milieu d'un
        // intervalle de 3e-10 machine, au-delà du figement : INFEASIBLE au niveau MACHINES. Le niveau est repris sans
        // presolve.
        Path docs = Path.of(System.getenv("SATISFACTORY_DOCS_DIR"));
        GameCatalog catalog = DocsCatalogLoader.load(docs.resolve("en-US.json"), docs.resolve("fr.json"));
        for (PowerBasis basis : PowerBasis.values()) {
            PlanRequest request = PlanRequest.of(Map.of(ItemId.of("Desc_QuartzCrystal_C"), Rate.perMinute(0.001)),
                            Progression.upToTier(catalog, 9), MapMaxima.load())
                    .withCriteria(Criterion.WEIGHTED_RESOURCES, Criterion.POWER, Criterion.MACHINES).withPowerBasis(basis);

            PlanResult first = new ProductionPlanner().plan(catalog, request);

            assertThat(first).as(basis.name()).isInstanceOfSatisfying(Plan.class,
                    plan -> assertThat(PlanVerifier.verify(catalog, request, plan)).isEmpty());
            assertThat(new ProductionPlanner().plan(catalog, request)).isEqualTo(first);
        }
    }

    @Test
    void the_cleanup_removes_the_dust_that_spends_the_freeze_slack_without_degrading_the_first_level() {
        // T5 (N-01 à N-03) : balayage de 644 plans, 16 gardaient de la poussière au ε par défaut et 3 à 1 % (coûts réduits
        // nuls sous dégénérescence, nettoyage qui faisait entrer une autre poussière). Résidu accepté : Space Elevator
        // Part 4 (recettes juste sous le seuil) et Silica à 1 %.
        Path docs = Path.of(System.getenv("SATISFACTORY_DOCS_DIR"));
        GameCatalog catalog = DocsCatalogLoader.load(docs.resolve("en-US.json"), docs.resolve("fr.json"));
        Set<SchematicId> unlocked = new HashSet<>(Progression.upToTier(catalog, 9).unlocked());
        catalog.schematics().stream().filter(s -> s.type() == SchematicType.ALTERNATE).forEach(s -> unlocked.add(s.id()));
        Criterion wr = Criterion.WEIGHTED_RESOURCES;
        Criterion power = Criterion.POWER;
        Criterion machines = Criterion.MACHINES;
        Object[][] cases = {
                {"Desc_IronRod_C", 1e-6, new Criterion[] {wr, power, machines}},
                {"Desc_IronRod_C", 1e-6, new Criterion[] {wr, machines}},
                {"Desc_ModularFrame_C", 1e-6, new Criterion[] {machines, wr, power}},
                {"Desc_Motor_C", 1e-6, new Criterion[] {wr, power, machines}},
                {"Desc_Motor_C", 1e-6, new Criterion[] {wr, machines}},
                {"Desc_SpaceElevatorPart_1_C", 1e-6, new Criterion[] {wr, power, machines}},
                {"Desc_SpaceElevatorPart_1_C", 1e-6, new Criterion[] {wr, machines}},
                {"Desc_SpaceElevatorPart_2_C", 1e-6, new Criterion[] {wr, power, machines}},
                {"Desc_SpaceElevatorPart_2_C", 1e-6, new Criterion[] {wr, machines}},
                {"Desc_SpaceElevatorPart_11_C", 1e-6, new Criterion[] {power, machines, wr}},
                {"Desc_PolymerResin_C", 1e-6, new Criterion[] {wr, power, machines}},
                {"Desc_NitricAcid_C", 1e-6, new Criterion[] {wr, power, machines}},
                {"Desc_NitricAcid_C", 1e-6, new Criterion[] {wr, machines}},
                {"BP_ItemDescriptorPortableMiner_C", 1e-6, new Criterion[] {machines, wr, power}},
                {"Desc_IronPlate_C", 0.01, new Criterion[] {power, machines, wr}},
                {"Desc_IronPlateReinforced_C", 0.01, new Criterion[] {wr, power, machines}},
        };
        for (Object[] c : cases) {
            String target = (String) c[0];
            double epsilon = (double) c[1];
            Criterion[] order = (Criterion[]) c[2];
            PlanRequest request = PlanRequest.of(Map.of(ItemId.of(target), Rate.perMinute(10)), new Progression(unlocked),
                    MapMaxima.load()).withFreezeTolerance(epsilon);

            Plan plan = (Plan) new ProductionPlanner().plan(catalog, request.withCriteria(order));
            Plan firstOnly = (Plan) new ProductionPlanner().plan(catalog, request.withCriteria(order[0]));

            String label = target + java.util.Arrays.toString(order) + " ε=" + epsilon;
            double largest = plan.recipes().stream().mapToDouble(RecipeUsage::machines).max().orElseThrow();
            assertThat(plan.recipes()).as(label).allMatch(u -> u.machines() >= 1e-4 * largest);
            // Borne figée du premier niveau, que le plan peut atteindre (au bruit du solveur près : 1e-9 relatif).
            double optimum = firstOnly.objectives().get(0).value();
            assertThat(plan.objectives().get(0).value()).as(label)
                    .isLessThanOrEqualTo(optimum * (1 + epsilon + 1e-9) + 1e-6);
        }
    }
}
