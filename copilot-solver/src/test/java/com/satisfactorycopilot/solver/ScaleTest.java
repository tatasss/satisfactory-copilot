package com.satisfactorycopilot.solver;

import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.Progression;
import com.satisfactorycopilot.domain.Rate;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static com.satisfactorycopilot.solver.Fixture.id;
import static com.satisfactorycopilot.solver.Fixture.of;
import static com.satisfactorycopilot.solver.LexicographicTest.fastAndSlow;
import static com.satisfactorycopilot.solver.LexicographicTest.recipes;
import static com.satisfactorycopilot.solver.ProductionPlannerTest.maxima;
import static com.satisfactorycopilot.solver.ProductionPlannerTest.plan;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Facteur d'échelle λ (étape 3, T3) : infaisabilité et goulots (D-13), mode maximiser (D-14), non borné (R-02). */
class ScaleTest {

    /** λ effectif = λ* × (1 − 1e-6) : à peine sous l'optimum. */
    static final double LAMBDA = 1e-5;

    static Bottleneck cap(String item) {
        return new Bottleneck(Bottleneck.Kind.CAP, id(item));
    }

    static Bottleneck forbidden(String item) {
        return new Bottleneck(Bottleneck.Kind.FORBIDDEN_SURPLUS, id(item));
    }

    static Infeasible infeasible(GameCatalog catalog, PlanRequest request) {
        PlanResult result = new ProductionPlanner().plan(catalog, request);
        assertThat(result).isInstanceOf(Infeasible.class);
        return (Infeasible) result;
    }

    /** Smelt : 1 Ore → 1 Ingot en 2 s (30/min par machine). Press : 1 Ore → 1 Plate en 2 s. */
    static GameCatalog smeltAndPress() {
        return new Fixture().raw("Ore").solid("Ingot", 2).solid("Plate", 3)
                .recipe("Recipe_Smelt_C", 2, of("Ore", 1), of("Ingot", 1))
                .recipe("Recipe_Press_C", 2, of("Ore", 1), of("Plate", 1))
                .build();
    }

    /**
     * Wash : 1 Ore → 1 Ingot + 1 Sludge (fluide, FORBIDDEN par défaut) en 2 s. Drain : 1 Sludge + 1 Coal → rien d'utile
     * (1 Ash sinkable) en 2 s : seule issue du Sludge, limitée par le charbon.
     */
    static GameCatalog sludge() {
        return new Fixture().raw("Ore").raw("Coal").solid("Ingot", 2).fluid("Sludge").solid("Ash", 1)
                .recipe("Recipe_Wash_C", 2, of("Ore", 1), of("Ingot", 1, "Sludge", 1))
                .recipe("Recipe_Drain_C", 2, of("Sludge", 1, "Coal", 1), of("Ash", 1))
                .build();
    }

    // --- X-01 : infaisable → λ ∈ [0, 1] et goulots ---

    @Test
    void an_infeasible_target_returns_the_largest_uniform_fraction_with_its_plan() {
        // 30 lingots/min demandés, plafond de 15 minerais/min : λ = 0,5, plan à 15 lingots/min, goulot le plafond.
        PlanRequest request = PlanRequest.of(Map.of(id("Ingot"), Rate.perMinute(30)), Progression.of(),
                maxima("Ore", 1000)).withCap(id("Ore"), Rate.perMinute(15));

        Infeasible infeasible = infeasible(smeltAndPress(), request);

        assertThat(infeasible.reason()).isEqualTo(Infeasible.Reason.LP_INFEASIBLE);
        assertThat(infeasible.lambda()).isCloseTo(0.5, within(LAMBDA));
        assertThat(infeasible.bottlenecks()).containsExactly(cap("Ore"));
        assertThat(infeasible.partial()).hasValueSatisfying(plan -> {
            assertThat(plan.scale()).isEqualTo(infeasible.lambda());
            assertThat(plan.targets().get(id("Ingot")).perMinute()).isEqualTo(30 * infeasible.lambda());
            assertThat(plan.bottlenecks()).containsExactly(cap("Ore"));
            assertThat(PlanVerifier.verify(smeltAndPress(), request, plan)).isEmpty();
        });
    }

    @Test
    void the_fraction_applies_uniformly_to_every_target() {
        // 30 lingots + 60 plaques/min sur 45 minerais/min : λ = 0,5 pour les deux, pas 30 lingots et 15 plaques.
        PlanRequest request = PlanRequest.of(Map.of(id("Ingot"), Rate.perMinute(30), id("Plate"), Rate.perMinute(60)),
                Progression.of(), maxima("Ore", 45));

        Infeasible infeasible = infeasible(smeltAndPress(), request);

        assertThat(infeasible.lambda()).isCloseTo(0.5, within(LAMBDA));
        Plan partial = infeasible.partial().orElseThrow();
        assertThat(partial.targets().get(id("Ingot")).perMinute()).isCloseTo(15, within(1e-3));
        assertThat(partial.targets().get(id("Plate")).perMinute()).isCloseTo(30, within(1e-3));
    }

    @Test
    void a_forbidden_by_product_without_outlet_gives_no_plan_and_names_it() {
        // Sans charbon, le Sludge n'a pas d'issue et ne peut pas être en surplus : rien n'est productible, λ = 0.
        PlanRequest request = PlanRequest.of(Map.of(id("Ingot"), Rate.perMinute(30)), Progression.of(),
                maxima("Ore", 1000, "Coal", 1000)).withCap(id("Coal"), Rate.ZERO);

        Infeasible infeasible = infeasible(sludge(), request);

        assertThat(infeasible.lambda()).isZero();
        assertThat(infeasible.partial()).isEmpty();
        assertThat(infeasible.bottlenecks()).contains(forbidden("Sludge"));
    }

    @Test
    void a_fraction_too_small_to_plan_counts_as_zero() {
        // 0,001 lingot/min, plafond de 1e-8 minerai/min : λ = 1e-5, mais λ × 0,001 = 1e-8/min, sous la plus petite cible
        // acceptée (1e-6/min) : rien d'utilisable, λ = 0 et pas de plan, mais le goulot est nommé.
        PlanRequest request = PlanRequest.of(Map.of(id("Ingot"), Rate.perMinute(0.001)), Progression.of(),
                maxima("Ore", 1000)).withCap(id("Ore"), Rate.perMinute(1e-8));

        Infeasible infeasible = infeasible(smeltAndPress(), request);

        assertThat(infeasible.lambda()).isZero();
        assertThat(infeasible.partial()).isEmpty();
        assertThat(infeasible.bottlenecks()).containsExactly(cap("Ore"));
    }

    @Test
    void each_reported_bottleneck_raises_the_fraction_when_relaxed() {
        // Minerai abondant, charbon plafonné à 15/min : le Sludge ne s'écoule qu'à 15/min, λ = 0,5. Goulots : le
        // plafond du charbon et le bilan strict du Sludge ; pas le minerai, ni le lingot. Test croisé : relâcher
        // chacun fait monter λ.
        PlanRequest request = PlanRequest.of(Map.of(id("Ingot"), Rate.perMinute(30)), Progression.of(),
                maxima("Ore", 1000, "Coal", 1000)).withCap(id("Coal"), Rate.perMinute(15));

        Infeasible infeasible = infeasible(sludge(), request);

        assertThat(infeasible.lambda()).isCloseTo(0.5, within(LAMBDA));
        assertThat(infeasible.bottlenecks()).containsExactlyInAnyOrder(cap("Coal"), forbidden("Sludge"));
        assertThat(new ProductionPlanner().plan(sludge(), request.withCap(id("Coal"), Rate.perMinute(30))))
                .isInstanceOf(Plan.class);
        assertThat(new ProductionPlanner().plan(sludge(), request.withSurplus(id("Sludge"), SurplusPolicy.ALLOWED)))
                .isInstanceOf(Plan.class);
    }

    @Test
    void an_unsaturated_cap_is_not_a_bottleneck_even_when_presolve_could_tighten_it() {
        // Sonde de T3 : avec le presolve d'ojAlgo, la borne implicite du charbon (5/min, déduite du Sludge) captait le
        // dual et le vrai goulot, le minerai, disparaissait. Charbon plafonné à 1 000/min, minerai à 15/min.
        PlanRequest request = PlanRequest.of(Map.of(id("Ingot"), Rate.perMinute(30)), Progression.of(),
                maxima("Ore", 15, "Coal", 1000));

        Infeasible infeasible = infeasible(sludge(), request);

        assertThat(infeasible.lambda()).isCloseTo(0.5, within(LAMBDA));
        assertThat(infeasible.bottlenecks()).containsExactly(cap("Ore"));
    }

    @Test
    void the_partial_plan_follows_the_requested_criteria() {
        // Fast et Slow coûtent le même minerai ; sous [WR, POWER], le plan à λ prend Slow (1 MW au lieu de 4).
        PlanRequest request = PlanRequest.of(Map.of(id("Ingot"), Rate.perMinute(30)), Progression.of(),
                maxima("Ore", 15)).withCriteria(Criterion.WEIGHTED_RESOURCES, Criterion.POWER);

        Plan partial = infeasible(fastAndSlow(), request).partial().orElseThrow();

        assertThat(recipes(partial)).containsExactly("Recipe_Slow_C");
        assertThat(partial.objectives()).extracting(Objective::level)
                .containsExactly(Criterion.WEIGHTED_RESOURCES, Criterion.POWER);
    }

    @Test
    void a_feasible_fixed_plan_has_scale_one_and_no_bottleneck() {
        Plan plan = plan(smeltAndPress(), PlanRequest.of(Map.of(id("Ingot"), Rate.perMinute(30)), Progression.of(),
                maxima("Ore", 30)));

        assertThat(plan.scale()).isEqualTo(1);
        assertThat(plan.bottlenecks()).isEmpty();
    }

    @Test
    void an_unreachable_target_carries_no_fraction() {
        GameCatalog catalog = new Fixture().raw("Ore").solid("Ingot", 2).solid("Gem", 5)
                .recipe("Recipe_Smelt_C", 2, of("Ore", 1), of("Ingot", 1))
                .build();

        Infeasible infeasible = infeasible(catalog, PlanRequest.of(Map.of(id("Gem"), Rate.perMinute(1)),
                Progression.of(), maxima("Ore", 100)));

        assertThat(infeasible.reason()).isEqualTo(Infeasible.Reason.UNREACHABLE);
        assertThat(infeasible.lambda()).isZero();
        assertThat(infeasible.partial()).isEmpty();
        assertThat(infeasible.bottlenecks()).isEmpty();
    }

    // --- X-02 : maximiser ---

    @Test
    void maximise_scales_the_proportions_as_far_as_the_caps_allow() {
        // Proportions 1 lingot : 2 plaques, 90 minerais/min (maximum de la carte, plafond par défaut) : λ = 30.
        PlanRequest request = PlanRequest.of(Map.of(id("Ingot"), Rate.perMinute(1), id("Plate"), Rate.perMinute(2)),
                Progression.of(), maxima("Ore", 90)).withMode(PlanMode.MAXIMISE);

        Plan plan = plan(smeltAndPress(), request);

        assertThat(plan.scale()).isCloseTo(30, within(30 * LAMBDA));
        assertThat(plan.scale()).isLessThan(30);
        assertThat(plan.targets().get(id("Ingot")).perMinute()).isEqualTo(plan.scale());
        assertThat(plan.targets().get(id("Plate")).perMinute()).isEqualTo(2 * plan.scale());
        assertThat(plan.bottlenecks()).containsExactly(cap("Ore"));
        assertThat(PlanVerifier.verify(smeltAndPress(), request, plan)).isEmpty();
    }

    @Test
    void maximise_with_nothing_producible_is_infeasible_at_zero() {
        PlanRequest request = PlanRequest.of(Map.of(id("Ingot"), Rate.perMinute(1)), Progression.of(),
                maxima("Ore", 90)).withCap(id("Ore"), Rate.ZERO).withMode(PlanMode.MAXIMISE);

        Infeasible infeasible = infeasible(smeltAndPress(), request);

        assertThat(infeasible.reason()).isEqualTo(Infeasible.Reason.LP_INFEASIBLE);
        assertThat(infeasible.lambda()).isZero();
        assertThat(infeasible.partial()).isEmpty();
        assertThat(infeasible.bottlenecks()).containsExactly(cap("Ore"));
    }

    // --- X-03 : non borné ---

    @Test
    void maximising_what_unlimited_water_makes_is_unbounded() {
        // L'eau a une recette d'extraction synthétique, sans plafond (D-09) : rien ne borne λ.
        GameCatalog catalog = new Fixture().syntheticWater().fluid("Steam")
                .recipe("Recipe_Boil_C", 2, of("Water", 1), of("Steam", 1))
                .build();
        PlanRequest request = PlanRequest.of(Map.of(id("Steam"), Rate.perMinute(10)), Progression.of(), Map.of())
                .withMode(PlanMode.MAXIMISE);

        PlanResult result = new ProductionPlanner().plan(catalog, request);

        assertThat(result).isInstanceOfSatisfying(Unbounded.class, u -> {
            assertThat(u.targets()).containsExactly(id("Steam"));
            assertThat(u.message()).contains("Desc_Steam_C");
        });
    }

    @Test
    void maximising_a_recipe_without_ingredient_is_unbounded() {
        GameCatalog catalog = new Fixture().raw("Ore").solid("Ingot", 2).solid("Charge", 4)
                .recipe("Recipe_Smelt_C", 2, of("Ore", 1), of("Ingot", 1))
                .recipe("Recipe_Vacuum_C", 2, of(), of("Charge", 1))
                .build();
        PlanRequest request = PlanRequest.of(Map.of(id("Charge"), Rate.perMinute(1)), Progression.of(),
                maxima("Ore", 90)).withMode(PlanMode.MAXIMISE);

        assertThat(new ProductionPlanner().plan(catalog, request)).isInstanceOf(Unbounded.class);
    }

    @Test
    void the_same_unlimited_target_is_a_plan_in_fixed_mode() {
        GameCatalog catalog = new Fixture().syntheticWater().fluid("Steam")
                .recipe("Recipe_Boil_C", 2, of("Water", 1), of("Steam", 1))
                .build();

        Plan plan = plan(catalog, PlanRequest.of(Map.of(id("Steam"), Rate.perMinute(10)), Progression.of(), Map.of()));

        assertThat(plan.scale()).isEqualTo(1);
    }

    @Test
    void maximising_with_one_capped_target_is_bounded_by_it() {
        // λ s'applique à toutes les cibles : la vapeur est illimitée, mais pas le lingot. λ = 90 / 1.
        GameCatalog catalog = new Fixture().syntheticWater().fluid("Steam").raw("Ore").solid("Ingot", 2)
                .recipe("Recipe_Boil_C", 2, of("Water", 1), of("Steam", 1))
                .recipe("Recipe_Smelt_C", 2, of("Ore", 1), of("Ingot", 1))
                .build();
        PlanRequest request = PlanRequest.of(Map.of(id("Steam"), Rate.perMinute(1), id("Ingot"), Rate.perMinute(1)),
                Progression.of(), maxima("Ore", 90)).withMode(PlanMode.MAXIMISE);

        Plan plan = plan(catalog, request);

        assertThat(plan.scale()).isCloseTo(90, within(90 * LAMBDA));
        assertThat(plan.bottlenecks()).containsExactly(cap("Ore"));
    }

    // --- Revue finale (T3 + T4) ---

    @Test
    void maximising_a_tiny_proportion_is_bounded() {
        // Défaut 3 : 1e-6 lingot/min en proportion, 5 000 minerais/min : λ = 5e9, mais 5 000 lingots/min, borné. La
        // garde porte sur le débit (λ × plus grande cible), pas sur λ.
        PlanRequest request = PlanRequest.of(Map.of(id("Ingot"), Rate.perMinute(1e-6)), Progression.of(),
                maxima("Ore", 5000)).withMode(PlanMode.MAXIMISE);

        Plan plan = plan(smeltAndPress(), request);

        assertThat(plan.targets().get(id("Ingot")).perMinute()).isCloseTo(5000, within(5000 * LAMBDA));
    }

    @Test
    void targets_of_very_different_magnitudes_never_end_in_an_exception() {
        // Défaut 2 : 10⁸ lingots/min et 10⁻³ plaque/min (rapport 10¹¹), la plaque bornée par le charbon. Ici le LP de λ
        // lui-même rompt (INFEASIBLE alors que λ = 0 est faisable) : un résultat explicite, jamais une exception. Le repli
        // par paliers, quand λ* est surestimé, est couvert sur les vraies données (RealGameSolverTest).
        GameCatalog catalog = new Fixture().raw("Ore").raw("Coal").solid("Ingot", 2).solid("Plate", 3)
                .recipe("Recipe_Smelt_C", 2, of("Ore", 1), of("Ingot", 1))
                .recipe("Recipe_Press_C", 2, of("Coal", 1), of("Plate", 1))
                .build();
        PlanRequest request = PlanRequest.of(Map.of(id("Ingot"), Rate.perMinute(1e8), id("Plate"), Rate.perMinute(1e-3)),
                Progression.of(), maxima("Ore", 1e6, "Coal", 1000)).withCap(id("Coal"), Rate.perMinute(5e-6));

        Infeasible infeasible = infeasible(catalog, request);

        assertThat(infeasible.reason()).isEqualTo(Infeasible.Reason.LP_INFEASIBLE);
        assertThat(infeasible.lambda()).isLessThanOrEqualTo(5e-3);
        infeasible.partial().ifPresent(p -> assertThat(PlanVerifier.verify(catalog, request, p)).isEmpty());
    }
}
