package com.satisfactorycopilot.solver;

import com.satisfactorycopilot.domain.Progression;
import com.satisfactorycopilot.domain.Rate;
import com.satisfactorycopilot.domain.GameCatalog;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static com.satisfactorycopilot.solver.Fixture.id;
import static com.satisfactorycopilot.solver.Fixture.of;
import static com.satisfactorycopilot.solver.ProductionPlannerTest.maxima;
import static com.satisfactorycopilot.solver.ProductionPlannerTest.plan;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Critères lexicographiques (étape 3, T2 : L-01 à L-04, D-02, D-03). */
class LexicographicTest {

    static final double EPS = 1e-6;

    @Test
    void by_default_one_weighted_resources_level_in_parts_per_million_of_the_map() {
        // Chaîne de plans_a_linear_chain : 75 minerais/min sur un maximum de 1 000, soit 75 000 ppm de la carte.
        Plan plan = plan(ProductionPlannerTest.ironChain().build(), PlanRequest.of(
                Map.of(id("Plate"), Rate.perMinute(50)), Progression.of(), maxima("Ore", 1000)));

        assertThat(plan.objectives()).hasSize(1);
        assertThat(plan.objectives().get(0).level()).isEqualTo(Criterion.WEIGHTED_RESOURCES);
        assertThat(plan.objectives().get(0).value()).isCloseTo(75_000, within(EPS));
    }

    /** Fast : 1 Ore → 1 Ingot en 2 s à 4 MW. Slow : la même en 4 s à 1 MW. Même minerai par lingot. */
    static GameCatalog fastAndSlow() {
        return new Fixture().raw("Ore").solid("Ingot", 2)
                .recipe("Recipe_Fast_C", 2, of("Ore", 1), of("Ingot", 1))
                .recipe("Recipe_Slow_C", 4, of("Ore", 1), of("Ingot", 1)).power("Recipe_Slow_C", 1)
                .build();
    }

    static PlanRequest thirtyIngots() {
        return PlanRequest.of(Map.of(id("Ingot"), Rate.perMinute(30)), Progression.of(), maxima("Ore", 1000));
    }

    static List<String> recipes(Plan plan) {
        return plan.recipes().stream().map(u -> u.recipe().id().value()).toList();
    }

    @Test
    void the_second_criterion_breaks_a_tie_on_the_first() {
        // 30 lingots/min = 30 minerais quelle que soit la recette. MACHINES : Fast × 1 contre Slow × 2.
        // POWER : Fast 1 × 4 = 4 MW contre Slow 2 × 1 = 2 MW.
        Plan byMachines = plan(fastAndSlow(), thirtyIngots().withCriteria(Criterion.WEIGHTED_RESOURCES, Criterion.MACHINES));
        Plan byPower = plan(fastAndSlow(), thirtyIngots().withCriteria(Criterion.WEIGHTED_RESOURCES, Criterion.POWER));

        assertThat(recipes(byMachines)).containsExactly("Recipe_Fast_C");
        assertThat(recipes(byPower)).containsExactly("Recipe_Slow_C");
        assertThat(byPower.objectives()).extracting(Objective::level)
                .containsExactly(Criterion.WEIGHTED_RESOURCES, Criterion.POWER);
        assertThat(byPower.objectives().get(1).value()).isCloseTo(2, within(EPS));
    }

    @Test
    void the_order_of_the_criteria_matters_when_they_conflict() {
        // Lean : 1 Ore → 1 Ingot en 2 s à 100 MW. Greedy : 2 Ore → 1 Ingot en 2 s à 1 MW. 30 lingots/min :
        // ressources d'abord → Lean (30 minerais, 100 MW) ; puissance d'abord → Greedy (60 minerais, 1 MW).
        GameCatalog catalog = new Fixture().raw("Ore").solid("Ingot", 2)
                .recipe("Recipe_Lean_C", 2, of("Ore", 1), of("Ingot", 1)).power("Recipe_Lean_C", 100)
                .recipe("Recipe_Greedy_C", 2, of("Ore", 2), of("Ingot", 1)).power("Recipe_Greedy_C", 1)
                .build();

        Plan resourcesFirst = plan(catalog, thirtyIngots().withCriteria(Criterion.WEIGHTED_RESOURCES, Criterion.POWER));
        Plan powerFirst = plan(catalog, thirtyIngots().withCriteria(Criterion.POWER, Criterion.WEIGHTED_RESOURCES));

        assertThat(recipes(resourcesFirst)).containsExactly("Recipe_Lean_C");
        assertThat(recipes(powerFirst)).containsExactly("Recipe_Greedy_C");
    }

    @Test
    void the_freeze_tolerance_lets_the_next_level_trade_a_little_of_the_previous_one() {
        // A : 1 Ore → 1 Ingot en 2 s à 100 MW (30 minerais pour 30 lingots). B : 151 Ore → 150 Ingot en 300 s à 1 MW
        // (30,2 minerais pour 30 lingots, +0,67 %). ε = 1e-6 : B dépasse le figement, A reste. ε = 1 % : B y entre,
        // et la puissance le choisit.
        GameCatalog catalog = new Fixture().raw("Ore").solid("Ingot", 2)
                .recipe("Recipe_A_C", 2, of("Ore", 1), of("Ingot", 1)).power("Recipe_A_C", 100)
                .recipe("Recipe_B_C", 300, of("Ore", 151), of("Ingot", 150)).power("Recipe_B_C", 1)
                .build();
        PlanRequest request = thirtyIngots().withCriteria(Criterion.WEIGHTED_RESOURCES, Criterion.POWER);

        assertThat(recipes(plan(catalog, request))).containsExactly("Recipe_A_C");
        assertThat(recipes(plan(catalog, request.withFreezeTolerance(0.01)))).containsExactly("Recipe_B_C");
    }

    @Test
    void a_level_whose_optimum_is_zero_does_not_make_the_next_one_infeasible() {
        // 120 m³ d'eau/min : seule la recette synthétique, aucune source libre, donc 0 ppm de la carte ; le niveau
        // MACHINES suit : 1 extracteur.
        GameCatalog catalog = new Fixture().raw("Ore").syntheticWater().build();

        Plan plan = plan(catalog, PlanRequest.of(Map.of(id("Water"), Rate.perMinute(120)), Progression.of(),
                maxima("Ore", 1000)).withCriteria(Criterion.WEIGHTED_RESOURCES, Criterion.MACHINES));

        assertThat(plan.objectives().get(0).value()).isCloseTo(0, within(EPS));
        assertThat(plan.objectives().get(1).value()).isCloseTo(1, within(EPS));
    }

    @Test
    void the_cleanup_keeps_a_tiny_recipe_that_is_really_needed() {
        // 30 lingots/min et 1e-5 Gear/min : Gear (1 Ingot → 1 Gear en 2 s) tourne à 1e-5 / 30 ≈ 3,3e-7 machine, sous le
        // seuil de nettoyage (10⁻³ × 1 machine), mais sans elle la cible Gear n'est pas atteinte : elle reste.
        GameCatalog catalog = new Fixture().raw("Ore").solid("Ingot", 2).solid("Gear", 3)
                .recipe("Recipe_Ingot_C", 2, of("Ore", 1), of("Ingot", 1))
                .recipe("Recipe_Gear_C", 2, of("Ingot", 1), of("Gear", 1))
                .build();

        Plan plan = plan(catalog, PlanRequest.of(Map.of(id("Ingot"), Rate.perMinute(30), id("Gear"), Rate.perMinute(1e-5)),
                Progression.of(), maxima("Ore", 1000)).withCriteria(Criterion.WEIGHTED_RESOURCES, Criterion.POWER));

        assertThat(recipes(plan)).containsExactly("Recipe_Ingot_C", "Recipe_Gear_C");
    }

    /** Clean : 1 Ore → 1 Ingot en 2 s. Dirty : 1 Ore → 1 Ingot + 1 Slag (sinkable) en 2 s. Même coût en minerai. */
    static Fixture cleanAndDirty() {
        return new Fixture().raw("Ore").solid("Ingot", 2).solid("Slag", 3)
                .recipe("Recipe_Clean_C", 2, of("Ore", 1), of("Ingot", 1))
                .recipe("Recipe_Dirty_C", 2, of("Ore", 1), of("Ingot", 1, "Slag", 1));
    }

    @Test
    void a_penalized_surplus_is_avoided_when_it_costs_nothing_else() {
        // L-03 : à coût égal, le niveau de pénalité ajouté en dernier écarte Dirty et son Slag.
        Plan plan = plan(cleanAndDirty().build(), thirtyIngots().withSurplus(id("Slag"), SurplusPolicy.PENALIZED));

        assertThat(recipes(plan)).containsExactly("Recipe_Clean_C");
        assertThat(plan.surplus()).isEmpty();
        assertThat(plan.objectives()).extracting(Objective::level)
                .containsExactly(Criterion.WEIGHTED_RESOURCES, SurplusPenalty.SURPLUS_PENALTY);
    }

    @Test
    void an_unavoidable_penalized_surplus_stays_where_forbidden_would_be_infeasible() {
        // Sans Clean (palier 1, hors progression), Dirty est seule : 30 Slag/min restent, pénalisés mais permis.
        GameCatalog catalog = new Fixture().raw("Ore").solid("Ingot", 2).solid("Slag", 3)
                .recipe("Recipe_Clean_C", 2, of("Ore", 1), of("Ingot", 1), 1)
                .recipe("Recipe_Dirty_C", 2, of("Ore", 1), of("Ingot", 1, "Slag", 1))
                .build();

        Plan penalized = plan(catalog, thirtyIngots().withSurplus(id("Slag"), SurplusPolicy.PENALIZED));
        PlanResult forbidden = new ProductionPlanner().plan(catalog, thirtyIngots().withSurplus(id("Slag"), SurplusPolicy.FORBIDDEN));

        assertThat(penalized.surplus().get(id("Slag")).rate().perMinute()).isCloseTo(30, within(EPS));
        assertThat(penalized.objectives().get(1).value()).isCloseTo(30, within(EPS));
        assertThat(forbidden).isInstanceOf(Infeasible.class);
    }

    // --- Revue de T2 ---

    @Test
    void the_default_single_criterion_keeps_the_optimal_small_recipe() {
        // D1 : 3 000 lingots/min et 0,05 Gear/min. GearA (1 Ingot → 1 Gear) et GearB (2 Ingot → 1 Gear), en 2 s.
        // GearA tourne à 0,05 / 30 ≈ 0,0017 machine, minuscule à côté des 100 fonderies, mais c'est l'optimum :
        // 3 000,05 minerais/min, et non 3 000,1 avec GearB. Un seul niveau : aucune poussière à nettoyer.
        GameCatalog catalog = new Fixture().raw("Ore").solid("Ingot", 2).solid("Gear", 3)
                .recipe("Recipe_Ingot_C", 2, of("Ore", 1), of("Ingot", 1))
                .recipe("Recipe_GearA_C", 2, of("Ingot", 1), of("Gear", 1))
                .recipe("Recipe_GearB_C", 2, of("Ingot", 2), of("Gear", 1))
                .build();

        Plan plan = plan(catalog, PlanRequest.of(Map.of(id("Ingot"), Rate.perMinute(3000), id("Gear"), Rate.perMinute(0.05)),
                Progression.of(), maxima("Ore", 100_000)));

        assertThat(recipes(plan)).containsExactly("Recipe_Ingot_C", "Recipe_GearA_C");
        assertThat(plan.extraction().get(id("Ore")).perMinute()).isCloseTo(3000.05, within(EPS));
    }

    @Test
    void a_later_level_does_not_spend_the_freeze_slack_on_dust() {
        // A : 1 Ore → 1 Ingot en 2 s. B : 10 001 Ore → 10 000 Ingot en 2 s, à peine plus cher en minerai (+0,01 %),
        // mais 300 000 lingots/min par machine. Sous [WR, MACHINES], B pourrait entrer pour une fraction infime dans la
        // marge du figement des ressources ; ses coûts réduits non nuls au premier niveau l'excluent.
        GameCatalog catalog = new Fixture().raw("Ore").solid("Ingot", 2)
                .recipe("Recipe_A_C", 2, of("Ore", 1), of("Ingot", 1))
                .recipe("Recipe_B_C", 2, of("Ore", 10_001), of("Ingot", 10_000))
                .build();

        Plan plan = plan(catalog, thirtyIngots().withCriteria(Criterion.WEIGHTED_RESOURCES, Criterion.MACHINES));

        assertThat(recipes(plan)).containsExactly("Recipe_A_C");
    }

    @Test
    void the_cleanup_never_trades_the_first_level_for_dust() {
        // T5 (N-02) : 3 000 lingots/min et 30 Gear/min. GearA (1 Ingot + 1 Rare → 1 Gear) est bridée par un plafond de
        // 0,05 Rare/min : 0,0017 machine contre ≈ 102 fonderies, de la poussière (1,6e-5 × la plus grande). Sans elle,
        // GearB (2 Ingot → 1 Gear) coûte 0,05 minerai de plus, +1,6e-5 relatif sur le premier niveau : sous l'ancienne
        // tolérance du nettoyage, mais au-delà de ε. Le premier niveau ne cède jamais plus que sa borne figée.
        GameCatalog catalog = new Fixture().raw("Ore").raw("Rare").solid("Ingot", 2).solid("Gear", 3)
                .recipe("Recipe_Ingot_C", 2, of("Ore", 1), of("Ingot", 1))
                .recipe("Recipe_GearA_C", 2, of("Ingot", 1, "Rare", 1), of("Gear", 1))
                .recipe("Recipe_GearB_C", 2, of("Ingot", 2), of("Gear", 1))
                .build();
        PlanRequest request = PlanRequest.of(Map.of(id("Ingot"), Rate.perMinute(3000), id("Gear"), Rate.perMinute(30)),
                        Progression.of(), maxima("Ore", 100_000, "Rare", 1e9))
                .withCap(id("Rare"), Rate.perMinute(0.05))
                .withCriteria(Criterion.WEIGHTED_RESOURCES, Criterion.MACHINES);

        Plan plan = plan(catalog, request);

        assertThat(recipes(plan)).containsExactly("Recipe_Ingot_C", "Recipe_GearA_C", "Recipe_GearB_C");
        assertThat(plan.extraction().get(id("Ore")).perMinute()).isCloseTo(3059.95, within(1e-3));
    }

    @Test
    void the_replayed_cleanup_does_not_compound_the_freeze_of_the_first_level() {
        // Revue de T5 (I1) : le rejeu refigeait le premier niveau à sa propre valeur × (1 + ε), et le niveau suivant
        // dépensait cette nouvelle marge : premier niveau final à +0,22 % de sa borne d'origine (ε = 2 %). GearA, bridée
        // par 0,05 Rare/min, est la poussière ; GearB (600 Ingot → 1 Gear) la remplace ; IngotFast (1,1 Ore, 0,2 s)
        // échange du minerai contre des machines.
        GameCatalog catalog = new Fixture().raw("Ore").raw("Rare").raw("Rock").solid("Ingot", 2).solid("Gear", 3)
                .solid("Plate", 1)
                .recipe("Recipe_Ingot_C", 2, of("Ore", 1), of("Ingot", 1))
                .recipe("Recipe_IngotFast_C", 0.2, of("Ore", 1.1), of("Ingot", 1))
                .recipe("Recipe_GearA_C", 2, of("Ingot", 1, "Rare", 1), of("Gear", 1))
                .recipe("Recipe_GearB_C", 2, of("Ingot", 600), of("Gear", 1))
                .recipe("Recipe_Plate_C", 2, of("Rock", 1), of("Plate", 1))
                .build();
        double epsilon = 0.02;
        PlanRequest request = PlanRequest.of(Map.of(id("Ingot"), Rate.perMinute(3000), id("Gear"), Rate.perMinute(15),
                        id("Plate"), Rate.perMinute(90_000)), Progression.of(),
                        maxima("Ore", 1e5, "Rare", 1e9, "Rock", 1e12))
                .withCap(id("Rare"), Rate.perMinute(0.05)).withFreezeTolerance(epsilon);

        Plan plan = plan(catalog, request.withCriteria(Criterion.WEIGHTED_RESOURCES, Criterion.MACHINES));
        double optimum = plan(catalog, request).objectives().get(0).value();

        assertThat(plan.objectives().get(0).value()).isLessThanOrEqualTo(optimum * (1 + epsilon + 1e-9) + 1e-6);
    }

    /**
     * Revue de T5 (second avis) : GearA (1 Ingot + 1 Rare → 1 Gear en 0,1 s) est bridée par 0,05 Rare/min, soit 8,3e-5
     * machine contre ≈ 100 fonderies, de la poussière ; GearB (1 Ingot → 1 Gear, cycle donné) fait le reste des 15
     * Gear/min. IngotFast (1,1 Ore, 0,2 s) échange du minerai contre des machines dans la marge ε = 2 %.
     */
    static GameCatalog fastAndCappedGears(double gearBCycle) {
        return new Fixture().raw("Ore").raw("Rare").raw("Rock").solid("Ingot", 2).solid("Gear", 3)
                .solid("Plate", 1).solid("Slag", 3)
                .recipe("Recipe_Ingot_C", 2, of("Ore", 1), of("Ingot", 1))
                .recipe("Recipe_IngotFast_C", 0.2, of("Ore", 1.1), of("Ingot", 1))
                .recipe("Recipe_GearA_C", 0.1, of("Ingot", 1, "Rare", 1), of("Gear", 1))
                .recipe("Recipe_GearB_C", gearBCycle, of("Ingot", 1), of("Gear", 1))
                .recipe("Recipe_Plate_C", 2, of("Rock", 1), of("Plate", 1))
                .build();
    }

    static PlanRequest gearsAtTwoPercent() {
        return PlanRequest.of(Map.of(id("Ingot"), Rate.perMinute(3000), id("Gear"), Rate.perMinute(15),
                        id("Plate"), Rate.perMinute(900)), Progression.of(), maxima("Ore", 1e5, "Rare", 1e9, "Rock", 1e12))
                .withCap(id("Rare"), Rate.perMinute(0.05)).withFreezeTolerance(0.02)
                .withCriteria(Criterion.WEIGHTED_RESOURCES, Criterion.MACHINES);
    }

    @Test
    void the_cleanup_removes_dust_when_it_costs_little_on_the_later_levels() {
        // N-01 : sans GearA, GearB (2 s) fait 0,05 Gear/min de plus pour +1,7e-3 machine, +1,5e-5 sur MACHINES.
        Plan plan = plan(fastAndCappedGears(2), gearsAtTwoPercent());

        assertThat(recipes(plan)).doesNotContain("Recipe_GearA_C");
    }

    @Test
    void the_cleanup_keeps_dust_whose_removal_costs_more_than_a_thousandth_on_a_later_level() {
        // N-03 : GearB lente (200 s), les mêmes 0,05 Gear/min coûtent 0,17 machine, +0,15 % sur MACHINES.
        Plan plan = plan(fastAndCappedGears(200), gearsAtTwoPercent());

        assertThat(recipes(plan)).contains("Recipe_GearA_C");
    }

    @Test
    void a_level_already_at_zero_does_not_move_the_cleaned_plan() {
        // Second avis de T5 : le rejeu résolvait aussi la pénalité nulle (Slag PENALIZED, jamais produit), dont l'objectif
        // identiquement nul laissait le niveau MACHINES dériver jusqu'à sa limite (+0,1 %).
        PlanRequest request = gearsAtTwoPercent();

        Plan without = plan(fastAndCappedGears(2), request);
        Plan penalized = plan(fastAndCappedGears(2), request.withSurplus(id("Slag"), SurplusPolicy.PENALIZED));

        assertThat(penalized.recipes()).isEqualTo(without.recipes());
    }

    @Test
    void a_later_level_survives_the_presolve_fixing_the_last_recipe_of_a_tiny_target() {
        // T6 (Q-01) : 0,001 Crystal/min. Les coûts réduits écartent Alt (plus chère en quartz) ; il ne reste que Crystal,
        // dans un intervalle si étroit que le presolve d'ojAlgo 58.0.0 la fixait au milieu, au-delà du figement des
        // ressources. Depuis 58.1.0, le cas ne déclenche plus la reprise sans presolve : non-régression du plan seulement.
        GameCatalog catalog = new Fixture().raw("Quartz").solid("Crystal", 50)
                .recipe("Recipe_Crystal_C", 8, of("Quartz", 5), of("Crystal", 3)).power("Recipe_Crystal_C", 22)
                .recipe("Recipe_Alt_C", 8, of("Quartz", 6), of("Crystal", 3)).power("Recipe_Alt_C", 1)
                .build();

        Plan plan = plan(catalog, PlanRequest.of(Map.of(id("Crystal"), Rate.perMinute(0.001)), Progression.of(),
                maxima("Quartz", 13_500)).withCriteria(Criterion.WEIGHTED_RESOURCES, Criterion.POWER, Criterion.MACHINES));

        assertThat(recipes(plan)).containsExactly("Recipe_Crystal_C");
    }

    @Test
    void a_level_already_at_zero_does_not_move_the_plan() {
        // D3 : Slag est PENALIZED mais aucune recette n'en produit : la pénalité vaut déjà 0, le niveau n'est pas
        // résolu et le plan est celui du seul niveau des ressources.
        GameCatalog catalog = new Fixture().raw("Ore").solid("Ingot", 2).solid("Slag", 3)
                .recipe("Recipe_Fast_C", 2, of("Ore", 1), of("Ingot", 1))
                .recipe("Recipe_Slow_C", 4, of("Ore", 1), of("Ingot", 1))
                .build();

        Plan without = plan(catalog, thirtyIngots());
        Plan penalized = plan(catalog, thirtyIngots().withSurplus(id("Slag"), SurplusPolicy.PENALIZED));

        assertThat(penalized.recipes()).isEqualTo(without.recipes());
        assertThat(penalized.objectives().get(1).value()).isZero();
    }

    @Test
    void the_absolute_freeze_margin_follows_tiny_targets() {
        // M1 : 1e-6 lingot/min. MACHINES d'abord : Fast (3,3e-8 machine) bat Slow (6,7e-8). Avec une marge absolue de
        // 1e-6 machine, le niveau POWER pourrait choisir Slow (moins de MW) ; la marge suit la plus petite cible.
        Plan plan = plan(fastAndSlow(), PlanRequest.of(Map.of(id("Ingot"), Rate.perMinute(1e-6)), Progression.of(),
                maxima("Ore", 1000)).withCriteria(Criterion.MACHINES, Criterion.POWER));

        assertThat(recipes(plan)).containsExactly("Recipe_Fast_C");
    }
}
