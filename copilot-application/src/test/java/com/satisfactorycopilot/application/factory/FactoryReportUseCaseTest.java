package com.satisfactorycopilot.application.factory;

import com.satisfactorycopilot.application.FixtureCatalog;
import com.satisfactorycopilot.application.catalog.CatalogSource;
import com.satisfactorycopilot.application.factory.FactoryReport.Cause;
import com.satisfactorycopilot.application.factory.FactoryReport.IdCount;
import com.satisfactorycopilot.application.factory.FactoryReport.ItemBalance;
import com.satisfactorycopilot.application.factory.FactoryReport.UnderusedGroup;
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
import com.satisfactorycopilot.solver.RecipeUsage;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

class FactoryReportUseCaseTest {

    private static final double TOLERANCE = 1e-6;
    private static final Position POSITION = new Position(100, 200, 300);

    private static final String REFINERY = "Build_OilRefinery_C";
    private static final String PLASTIC = "Recipe_Plastic_C";
    private static final String RECYCLED_PLASTIC = "Recipe_Alternate_Plastic_1_C";
    private static final String MINER = "Build_MinerMk1_C";
    private static final String WATER_PUMP = "Build_WaterPump_C";

    private final FactoryReportUseCase useCase = new FactoryReportUseCase(FixtureCatalog.catalogSource());

    private static SnapshotMachine producing(String machine, String recipe, double clock, Double productivity) {
        return new SnapshotMachine("PRODUCTION", machine, recipe, null, clock, productivity, POSITION, List.of(),
                List.of(), null, null);
    }

    private static SnapshotMachine withStacks(SnapshotMachine m, List<Stack> inputs, List<Stack> outputs) {
        return new SnapshotMachine(m.kind(), m.machineId(), m.recipeId(), m.resourceItemId(), m.clock(),
                m.productivity(), m.position(), inputs, outputs, m.capacityMW(), m.instantMW());
    }

    private static SnapshotMachine extracting(String machine, String resource, double clock, Double productivity) {
        return new SnapshotMachine("EXTRACTION", machine, null, resource, clock, productivity, POSITION, List.of(),
                List.of(), null, null);
    }

    private static SnapshotMachine generating(String machine, double capacityMW, Double productivity) {
        return new SnapshotMachine("GENERATION", machine, null, null, 1.0, productivity, POSITION, List.of(),
                List.of(), capacityMW, null);
    }

    private static SnapshotMachine consuming(String machine, double instantMW) {
        return new SnapshotMachine("CONSUMER", machine, null, null, 1.0, null, POSITION, List.of(), List.of(), null,
                instantMW);
    }

    private static String machineName(String id) {
        return FixtureCatalog.catalogSource().catalog().machine(MachineId.of(id)).orElseThrow().name();
    }

    private static String recipeName(String id) {
        return FixtureCatalog.catalogSource().catalog().recipe(RecipeId.of(id)).orElseThrow().name();
    }

    private FactoryReport report(SnapshotMachine... machines) {
        return useCase.report(new FactorySnapshot(List.of(), List.of(machines)));
    }

    private static ItemBalance balanceOf(FactoryReport report, String itemId) {
        return report.balance().stream().filter(b -> b.itemId().equals(itemId)).findFirst().orElseThrow();
    }

    private static double nominalPower(double megawatts, double clock) {
        return megawatts * Math.pow(clock, RecipeUsage.CLOCK_EXPONENT);
    }

    // --- Bilan par item (bloc 1, D-116)

    @Test
    void balances_a_machine_at_full_clock_and_full_productivity() {
        FactoryReport report = report(producing(REFINERY, PLASTIC, 1.0, 1.0));

        assertThat(balanceOf(report, "Desc_LiquidOil_C").consumedPerMinute()).isCloseTo(30, within(TOLERANCE));
        assertThat(balanceOf(report, "Desc_Plastic_C").producedPerMinute()).isCloseTo(20, within(TOLERANCE));
        assertThat(balanceOf(report, "Desc_HeavyOilResidue_C").producedPerMinute()).isCloseTo(10, within(TOLERANCE));
        assertThat(balanceOf(report, "Desc_Plastic_C").netPerMinute()).isCloseTo(20, within(TOLERANCE));
        assertThat(balanceOf(report, "Desc_LiquidOil_C").netPerMinute()).isCloseTo(-30, within(TOLERANCE));
    }

    @Test
    void balances_the_real_rate_at_half_productivity() {
        FactoryReport report = report(producing(REFINERY, PLASTIC, 1.0, 0.5));

        assertThat(balanceOf(report, "Desc_Plastic_C").producedPerMinute()).isCloseTo(10, within(TOLERANCE));
        assertThat(balanceOf(report, "Desc_LiquidOil_C").consumedPerMinute()).isCloseTo(15, within(TOLERANCE));
    }

    @Test
    void balances_an_overclocked_machine_at_its_clock() {
        FactoryReport report = report(producing(REFINERY, PLASTIC, 2.0, 1.0));

        assertThat(balanceOf(report, "Desc_Plastic_C").producedPerMinute()).isCloseTo(40, within(TOLERANCE));
    }

    @Test
    void adds_the_machines_of_the_same_recipe() {
        FactoryReport report = report(producing(REFINERY, PLASTIC, 1.0, 1.0), producing(REFINERY, PLASTIC, 1.0, 0.5));

        assertThat(balanceOf(report, "Desc_Plastic_C").producedPerMinute()).isCloseTo(30, within(TOLERANCE));
    }

    @Test
    void brings_a_productivity_above_one_back_to_one() {
        FactoryReport report = report(producing(REFINERY, PLASTIC, 1.0, 1.04));

        assertThat(balanceOf(report, "Desc_Plastic_C").producedPerMinute()).isCloseTo(20, within(TOLERANCE));
    }

    @Test
    void leaves_an_unmeasured_machine_out_of_the_balance_and_counts_it_by_recipe() {
        FactoryReport report = report(producing(REFINERY, PLASTIC, 1.0, null), producing(REFINERY, PLASTIC, 1.0, null),
                producing(REFINERY, RECYCLED_PLASTIC, 1.0, null));

        assertThat(report.balance()).isEmpty();
        assertThat(report.unmeasured().recipes()).containsExactly(new IdCount(PLASTIC, "Plastique", 2),
                new IdCount(RECYCLED_PLASTIC, recipeName(RECYCLED_PLASTIC), 1));
        assertThat(report.underused()).isEmpty();
    }

    @Test
    void omits_the_items_whose_production_and_consumption_are_both_null() {
        FactoryReport report = report(producing(REFINERY, PLASTIC, 1.0, 0.0));

        assertThat(report.balance()).isEmpty();
    }

    @Test
    void sorts_the_balance_by_ascending_net_so_that_the_emptying_items_come_first() {
        FactoryReport report = report(producing(REFINERY, PLASTIC, 1.0, 1.0));

        assertThat(report.balance()).extracting(ItemBalance::itemId)
                .containsExactly("Desc_LiquidOil_C", "Desc_HeavyOilResidue_C", "Desc_Plastic_C");
    }

    @Test
    void counts_a_machine_without_recipe_by_machine_and_keeps_it_out_of_the_balance() {
        FactoryReport report = report(producing("Build_ConstructorMk1_C", null, 1.0, 0.0),
                producing("Build_ConstructorMk1_C", " ", 1.0, null));

        assertThat(report.ignored().noRecipe()).containsExactly(new IdCount("Build_ConstructorMk1_C",
                "Constructeur", 2));
        assertThat(report.balance()).isEmpty();
        assertThat(report.unmeasured().recipes()).isEmpty();
    }

    @Test
    void counts_unknown_recipes_and_unknown_machines_without_failing() {
        FactoryReport report = report(
                producing(REFINERY, "Recipe_Futur_C", 1.0, 1.0),
                producing(REFINERY, "Recipe_Futur_C", 1.0, 0.2),
                producing("Build_Futur_C", PLASTIC, 1.0, 1.0),
                extracting("Build_Futur_C", "Desc_X_C", 1.0, 1.0),
                generating("Build_Autre_C", 100, 1.0),
                consuming("Build_Autre_C", 5));

        assertThat(report.ignored().unknownRecipes()).containsExactly(new IdCount("Recipe_Futur_C", null, 2));
        // Un générateur inconnu n'est pas ignoré : sa production est comptée par id (m2).
        assertThat(report.ignored().unknownMachines()).containsExactly(new IdCount("Build_Futur_C", null, 2),
                new IdCount("Build_Autre_C", null, 1));
        assertThat(report.balance()).isEmpty();
        assertThat(report.underused()).isEmpty();
        assertThat(report.power().consumedAverageMW()).isZero();
        assertThat(report.power().producedMW()).isCloseTo(100, within(TOLERANCE));
    }

    @Test
    void takes_the_recipe_as_truth_when_it_is_made_on_another_machine_than_the_one_named() {
        FactoryReport report = report(producing("Build_ConstructorMk1_C", PLASTIC, 1.0, 1.0));

        assertThat(balanceOf(report, "Desc_Plastic_C").producedPerMinute()).isCloseTo(20, within(TOLERANCE));
        assertThat(report.power().consumedAverageMW()).isCloseTo(30, within(TOLERANCE));
    }

    @Test
    void rejects_an_invalid_snapshot_with_the_field_errors() {
        SnapshotMachine invalid = producing(REFINERY, PLASTIC, 0.0, 1.0);

        assertThatThrownBy(() -> report(invalid)).isInstanceOf(InvalidFactorySnapshotException.class)
                .satisfies(e -> assertThat(((InvalidFactorySnapshotException) e).errors())
                        .extracting(error -> error.field()).containsExactly("machines[0].clock"));
    }

    @Test
    void reports_an_empty_factory_as_an_empty_report() {
        FactoryReport report = report();

        assertThat(report.balance()).isEmpty();
        assertThat(report.underused()).isEmpty();
        assertThat(report.extractors()).isEmpty();
        assertThat(report.power().consumedAverageMW()).isZero();
        assertThat(report.progress().highestTier()).isNull();
        assertThat(report.ignored().unknownSchematics()).isZero();
    }

    // --- Extracteurs (D-117)

    @Test
    void puts_a_water_extractor_in_the_balance_through_its_synthetic_recipe() {
        FactoryReport report = report(extracting(WATER_PUMP, "Desc_Water_C", 1.0, 0.5));

        ItemBalance water = balanceOf(report, "Desc_Water_C");
        assertThat(water.producedPerMinute()).isCloseTo(60, within(TOLERANCE));
        assertThat(water.productionUnknown()).isFalse();
    }

    @Test
    void leaves_the_production_of_a_miner_unknown_and_never_invents_a_value() {
        FactoryReport report = report(extracting(MINER, "Desc_LiquidOil_C", 1.0, 1.0),
                producing(REFINERY, PLASTIC, 1.0, 1.0));

        ItemBalance oil = balanceOf(report, "Desc_LiquidOil_C");
        assertThat(oil.productionUnknown()).isTrue();
        assertThat(oil.producedPerMinute()).isZero();
        assertThat(oil.consumedPerMinute()).isCloseTo(30, within(TOLERANCE));
        assertThat(balanceOf(report, "Desc_Plastic_C").productionUnknown()).isFalse();
    }

    @Test
    void shows_an_unknown_production_item_even_when_nothing_consumes_it() {
        FactoryReport report = report(extracting(MINER, "Desc_LiquidOil_C", 1.0, 1.0));

        assertThat(report.balance()).containsExactly(new ItemBalance("Desc_LiquidOil_C", 0, 0, 0, true));
    }

    @Test
    void groups_extractors_by_machine_and_resource_with_their_underused_count() {
        FactoryReport report = report(
                extracting(MINER, "Desc_LiquidOil_C", 1.0, 1.0),
                extracting(MINER, "Desc_LiquidOil_C", 1.0, 0.3),
                extracting(MINER, "Desc_Water_C", 1.0, null),
                extracting(WATER_PUMP, "Desc_Water_C", 1.0, 0.97));

        assertThat(report.extractors()).containsExactlyInAnyOrder(
                new FactoryReport.ExtractorGroup(MINER, "Foreuse Mk.1", "Desc_LiquidOil_C", 2, 1),
                new FactoryReport.ExtractorGroup(MINER, "Foreuse Mk.1", "Desc_Water_C", 1, 0),
                new FactoryReport.ExtractorGroup(WATER_PUMP, machineName(WATER_PUMP), "Desc_Water_C", 1, 0));
        assertThat(report.unmeasured().machines()).containsExactly(new IdCount(MINER, "Foreuse Mk.1", 1));
    }

    @Test
    void keeps_an_extractor_of_an_unknown_resource_in_its_group_but_out_of_the_balance() {
        FactoryReport report = report(extracting(MINER, "Desc_Futur_C", 1.0, 1.0),
                extracting(MINER, null, 1.0, 1.0));

        assertThat(report.balance()).isEmpty();
        assertThat(report.extractors()).hasSize(2);
        assertThat(report.ignored().unknownMachines()).isEmpty();
    }

    // --- Machines arrêtées ou sous-utilisées (bloc 2, D-123)

    @Test
    void flags_a_machine_below_the_threshold_but_not_at_the_threshold() {
        FactoryReport report = report(producing(REFINERY, PLASTIC, 1.0, FactoryReportUseCase.UNDERUSE_THRESHOLD),
                producing(REFINERY, PLASTIC, 1.0, 0.949));

        assertThat(FactoryReportUseCase.UNDERUSE_THRESHOLD).isEqualTo(0.95);
        assertThat(report.underused()).singleElement().satisfies(group -> assertThat(group.count()).isEqualTo(1));
    }

    @Test
    void computes_the_lost_production_on_the_first_product_of_the_recipe() {
        FactoryReport report = report(producing(REFINERY, PLASTIC, 2.0, 0.25), producing(REFINERY, PLASTIC, 1.0, 0.5));

        UnderusedGroup group = report.underused().getFirst();
        assertThat(group.recipeId()).isEqualTo(PLASTIC);
        assertThat(group.machineId()).isEqualTo(REFINERY);
        assertThat(group.count()).isEqualTo(2);
        assertThat(group.lostItemId()).isEqualTo("Desc_Plastic_C");
        // 40 - 10 pour la première machine, 20 - 10 pour la seconde.
        assertThat(group.lostPerMinute()).isCloseTo(40, within(TOLERANCE));
    }

    @Test
    void describes_each_underused_machine_by_productivity_clock_and_position_lowest_productivity_first() {
        FactoryReport report = report(producing(REFINERY, PLASTIC, 1.5, 0.6), producing(REFINERY, PLASTIC, 1.0, 0.1));

        assertThat(report.underused().getFirst().machines()).extracting(FactoryReport.UnderusedMachine::productivity)
                .containsExactly(0.1, 0.6);
        FactoryReport.UnderusedMachine second = report.underused().getFirst().machines().get(1);
        assertThat(second.clock()).isEqualTo(1.5);
        assertThat(second.position()).isEqualTo(POSITION);
    }

    @Test
    void names_the_missing_input_when_a_solid_ingredient_is_below_one_cycle() {
        SnapshotMachine machine = withStacks(producing(REFINERY, RECYCLED_PLASTIC, 1.0, 0.1),
                List.of(new Stack("Desc_Rubber_C", 5)), List.of(new Stack("Desc_Plastic_C", 0)));

        FactoryReport.UnderusedMachine result = report(machine).underused().getFirst().machines().getFirst();

        assertThat(result.cause()).isEqualTo(Cause.INPUT_MISSING);
        assertThat(result.causeItemId()).isEqualTo("Desc_Rubber_C");
    }

    @Test
    void names_the_missing_input_when_the_ingredient_is_absent_from_the_slots() {
        FactoryReport.UnderusedMachine result = report(producing(REFINERY, RECYCLED_PLASTIC, 1.0, 0.0))
                .underused().getFirst().machines().getFirst();

        assertThat(result.cause()).isEqualTo(Cause.INPUT_MISSING);
        assertThat(result.causeItemId()).isEqualTo("Desc_Rubber_C");
    }

    @Test
    void sums_the_slots_holding_the_same_item_before_comparing_with_one_cycle() {
        SnapshotMachine machine = withStacks(producing(REFINERY, RECYCLED_PLASTIC, 1.0, 0.1),
                List.of(new Stack("Desc_Rubber_C", 4), new Stack("Desc_Rubber_C", 2)), List.of());

        FactoryReport.UnderusedMachine result = report(machine).underused().getFirst().machines().getFirst();

        assertThat(result.cause()).isEqualTo(Cause.OUTPUT_BLOCKED);
        assertThat(result.causeItemId()).isNull();
    }

    @Test
    void blames_the_output_when_every_input_is_sufficient_and_does_not_look_for_fluids_in_the_slots() {
        // La recette d'origine n'a que du pétrole en entrée : un fluide ne passe pas par les emplacements.
        FactoryReport.UnderusedMachine result = report(producing(REFINERY, PLASTIC, 1.0, 0.2))
                .underused().getFirst().machines().getFirst();

        assertThat(result.cause()).isEqualTo(Cause.OUTPUT_BLOCKED);
    }

    @Test
    void gives_a_cause_to_a_stopped_machine_with_zero_productivity() {
        FactoryReport.UnderusedMachine result = report(producing(REFINERY, PLASTIC, 1.0, 0.0))
                .underused().getFirst().machines().getFirst();

        assertThat(result.productivity()).isZero();
        assertThat(result.cause()).isEqualTo(Cause.OUTPUT_BLOCKED);
    }

    @Test
    void blames_the_output_of_an_underused_extractor_only_when_its_output_is_not_empty() {
        SnapshotMachine full = withStacks(extracting(MINER, "Desc_LiquidOil_C", 1.0, 0.2), List.of(),
                List.of(new Stack("Desc_LiquidOil_C", 3)));
        SnapshotMachine empty = withStacks(extracting(MINER, "Desc_LiquidOil_C", 1.0, 0.5), List.of(),
                List.of(new Stack("Desc_LiquidOil_C", 0)));

        FactoryReport report = report(full, empty);

        assertThat(report.underused()).singleElement().satisfies(group -> {
            assertThat(group.recipeId()).isNull();
            assertThat(group.machineId()).isEqualTo(MINER);
            assertThat(group.resourceItemId()).isEqualTo("Desc_LiquidOil_C");
            assertThat(group.machines()).extracting(FactoryReport.UnderusedMachine::cause)
                    .containsExactly(Cause.OUTPUT_BLOCKED, null);
        });
    }

    @Test
    void leaves_the_lost_production_of_a_miner_null_but_computes_it_for_water() {
        FactoryReport report = report(extracting(MINER, "Desc_LiquidOil_C", 1.0, 0.2),
                extracting(WATER_PUMP, "Desc_Water_C", 2.0, 0.5));

        UnderusedGroup miner = report.underused().stream().filter(g -> g.machineId().equals(MINER)).findFirst().orElseThrow();
        UnderusedGroup water = report.underused().stream().filter(g -> g.machineId().equals(WATER_PUMP)).findFirst().orElseThrow();
        assertThat(miner.lostPerMinute()).isNull();
        assertThat(miner.lostItemId()).isNull();
        assertThat(water.lostItemId()).isEqualTo("Desc_Water_C");
        assertThat(water.lostPerMinute()).isCloseTo(120, within(TOLERANCE));
    }

    @Test
    void sorts_the_groups_by_decreasing_lost_production_with_the_unknown_loss_last() {
        FactoryReport report = report(
                extracting(MINER, "Desc_LiquidOil_C", 1.0, 0.2),
                producing(REFINERY, PLASTIC, 1.0, 0.5),
                producing(REFINERY, RECYCLED_PLASTIC, 1.0, 0.5));

        // Plastique recyclé : 60 × 0,5 = 30 perdus ; plastique : 20 × 0,5 = 10 perdus ; foreuse : inconnu.
        assertThat(report.underused()).extracting(UnderusedGroup::machineId, UnderusedGroup::recipeId)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(REFINERY, RECYCLED_PLASTIC),
                        org.assertj.core.groups.Tuple.tuple(REFINERY, PLASTIC),
                        org.assertj.core.groups.Tuple.tuple(MINER, null));
    }

    // --- Électricité (bloc 3, D-10, D-116, D-124)

    @Test
    void applies_the_clock_law_and_the_productivity_to_the_power_of_a_production_machine() {
        FactoryReport.Power power = report(producing(REFINERY, PLASTIC, 2.0, 0.5)).power();

        double atClock = nominalPower(30, 2.0);
        assertThat(power.consumedMinMW()).isCloseTo(atClock * 0.5, within(TOLERANCE));
        assertThat(power.consumedMaxMW()).isCloseTo(atClock * 0.5, within(TOLERANCE));
        assertThat(power.consumedAverageMW()).isCloseTo(atClock * 0.5, within(TOLERANCE));
        assertThat(power.clockedMinMW()).isCloseTo(atClock, within(TOLERANCE));
        assertThat(power.clockedMaxMW()).isCloseTo(atClock, within(TOLERANCE));
    }

    @Test
    void applies_the_clock_law_to_the_nominal_power_of_an_extractor() {
        FactoryReport.Power power = report(extracting(MINER, "Desc_LiquidOil_C", 1.5, 1.0)).power();

        assertThat(power.consumedAverageMW()).isCloseTo(nominalPower(5, 1.5), within(TOLERANCE));
    }

    @Test
    void counts_a_water_extractor_at_its_machine_power() {
        FactoryReport.Power power = report(extracting(WATER_PUMP, "Desc_Water_C", 1.0, 1.0)).power();

        assertThat(power.consumedAverageMW()).isCloseTo(20, within(TOLERANCE));
    }

    @Test
    void counts_the_clocked_power_of_an_unmeasured_machine_apart_from_the_consumption() {
        FactoryReport.Power power = report(producing(REFINERY, PLASTIC, 1.0, null),
                extracting(MINER, "Desc_LiquidOil_C", 1.0, null)).power();

        assertThat(power.consumedAverageMW()).isZero();
        assertThat(power.clockedMaxMW()).isZero();
        assertThat(power.unmeasuredClockedMinMW()).isCloseTo(35, within(TOLERANCE));
        assertThat(power.unmeasuredClockedMaxMW()).isCloseTo(35, within(TOLERANCE));
    }

    @Test
    void counts_an_instant_consumer_at_its_instant_power() {
        FactoryReport.Power power = report(consuming("Build_PipelinePump_C", 4), consuming("Build_PipelinePump_C", 0.1))
                .power();

        assertThat(power.consumedMinMW()).isCloseTo(4.1, within(TOLERANCE));
        assertThat(power.consumedMaxMW()).isCloseTo(4.1, within(TOLERANCE));
        assertThat(power.consumption()).extracting(FactoryReport.Consumption::machineId, FactoryReport.Consumption::count)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("Build_PipelinePump_C", 2));
    }

    @Test
    void multiplies_the_capacity_of_a_generator_by_its_productivity_and_counts_the_unmeasured_apart() {
        FactoryReport.Power power = report(generating("Build_GeneratorCoal_C", 150, 0.8),
                generating("Build_GeneratorCoal_C", 75, 1.0), generating("Build_GeneratorCoal_C", 20, null)).power();

        assertThat(power.producedMW()).isCloseTo(195, within(TOLERANCE));
        assertThat(power.capacityMW()).isCloseTo(225, within(TOLERANCE));
        assertThat(power.unmeasuredCapacityMW()).isCloseTo(20, within(TOLERANCE));
        assertThat(power.production()).containsExactly(new FactoryReport.Production("Build_GeneratorCoal_C",
                machineName("Build_GeneratorCoal_C"), 2, 195, 225));
    }

    @Test
    void gives_the_gap_between_production_and_average_consumption() {
        FactoryReport.Power power = report(generating("Build_GeneratorCoal_C", 100, 1.0),
                producing(REFINERY, PLASTIC, 1.0, 1.0), consuming("Build_PipelinePump_C", 4)).power();

        assertThat(power.balanceMW()).isCloseTo(100 - 34, within(TOLERANCE));
    }

    @Test
    void splits_the_consumption_by_machine_with_the_largest_first() {
        FactoryReport.Power power = report(extracting(MINER, "Desc_LiquidOil_C", 1.0, 1.0),
                producing(REFINERY, PLASTIC, 1.0, 1.0), consuming("Build_PipelinePump_C", 4)).power();

        assertThat(power.consumption()).extracting(FactoryReport.Consumption::machineId)
                .containsExactly(REFINERY, MINER, "Build_PipelinePump_C");
    }

    // --- Noms des machines et des recettes (le client n'a que ceux des items)

    @Test
    void names_the_recipe_and_the_machine_of_an_underused_group() {
        UnderusedGroup group = report(producing(REFINERY, PLASTIC, 1.0, 0.5)).underused().getFirst();

        assertThat(group.recipeName()).isEqualTo("Plastique");
        assertThat(group.machineName()).isEqualTo("Raffinerie");
    }

    @Test
    void names_the_machine_of_an_underused_extractor_group_without_recipe_name() {
        UnderusedGroup group = report(extracting(MINER, "Desc_LiquidOil_C", 1.0, 0.2)).underused().getFirst();

        assertThat(group.recipeName()).isNull();
        assertThat(group.machineName()).isEqualTo("Foreuse Mk.1");
    }

    @Test
    void names_the_machines_of_the_consumption_and_of_the_production() {
        FactoryReport.Power power = report(producing(REFINERY, PLASTIC, 1.0, 1.0), consuming("Build_PipelinePump_C", 4),
                generating("Build_GeneratorCoal_C", 100, 1.0)).power();

        assertThat(power.consumption()).extracting(FactoryReport.Consumption::machineName)
                .containsExactly("Raffinerie", machineName("Build_PipelinePump_C"));
        assertThat(power.production()).extracting(FactoryReport.Production::machineName)
                .containsExactly(machineName("Build_GeneratorCoal_C"));
    }

    @Test
    void names_the_known_ids_of_the_unmeasured_and_of_the_machines_without_recipe_and_gives_no_name_to_unknown_ones() {
        FactoryReport report = report(producing(REFINERY, PLASTIC, 1.0, null),
                extracting(MINER, "Desc_LiquidOil_C", 1.0, null), producing("Build_ConstructorMk1_C", null, 1.0, 1.0),
                producing(REFINERY, "Recipe_Futur_C", 1.0, 1.0));

        assertThat(report.unmeasured().recipes()).containsExactly(new IdCount(PLASTIC, "Plastique", 1));
        assertThat(report.unmeasured().machines()).containsExactly(new IdCount(MINER, "Foreuse Mk.1", 1));
        assertThat(report.ignored().noRecipe()).containsExactly(new IdCount("Build_ConstructorMk1_C", "Constructeur", 1));
        assertThat(report.ignored().unknownRecipes()).containsExactly(new IdCount("Recipe_Futur_C", null, 1));
    }

    // --- Générateur inconnu du catalogue (m2) et consommateur sans mesure (m4)

    @Test
    void counts_the_production_of_a_generator_unknown_to_the_catalog_by_id_without_name() {
        // Réel : le brûleur du HUB (Build_GeneratorIntegratedBiomass_C) n'est pas dans les Docs.
        FactoryReport report = report(generating("Build_GeneratorIntegratedBiomass_C", 30, 0.5),
                generating("Build_GeneratorIntegratedBiomass_C", 30, 1.0));

        assertThat(report.power().producedMW()).isCloseTo(45, within(TOLERANCE));
        assertThat(report.power().capacityMW()).isCloseTo(60, within(TOLERANCE));
        assertThat(report.power().production()).containsExactly(
                new FactoryReport.Production("Build_GeneratorIntegratedBiomass_C", null, 2, 45, 60));
        assertThat(report.ignored().unknownMachines()).isEmpty();
    }

    @Test
    void counts_an_unmeasured_generator_unknown_to_the_catalog_in_the_unmeasured_machines() {
        FactoryReport report = report(generating("Build_GeneratorIntegratedBiomass_C", 30, null));

        assertThat(report.power().unmeasuredCapacityMW()).isCloseTo(30, within(TOLERANCE));
        assertThat(report.unmeasured().machines())
                .containsExactly(new IdCount("Build_GeneratorIntegratedBiomass_C", null, 1));
        assertThat(report.ignored().unknownMachines()).isEmpty();
    }

    @Test
    void counts_a_consumer_without_instant_power_as_unmeasured_and_not_as_a_pump_at_zero() {
        SnapshotMachine silent = new SnapshotMachine("CONSUMER", "Build_PipelinePump_C", null, null, 1.0, null, POSITION,
                List.of(), List.of(), null, null);

        FactoryReport report = report(silent, consuming("Build_PipelinePump_C", 4));

        assertThat(report.unmeasured().machines())
                .containsExactly(new IdCount("Build_PipelinePump_C", machineName("Build_PipelinePump_C"), 1));
        assertThat(report.power().consumption()).extracting(FactoryReport.Consumption::count).containsExactly(1);
        assertThat(report.power().consumedAverageMW()).isCloseTo(4, within(TOLERANCE));
    }

    // --- Progression (D-122)

    @Test
    void reads_the_progression_from_the_known_schematics() {
        FactorySnapshot snapshot = new FactorySnapshot(List.of("Schematic_5-1_C", "Schematic_3-1_C",
                "Research_Sulfur_LiquidFuel_C", "Research_Mycelia_ResidualFuel_C", "Schematic_Alternate_Plastic1_C",
                "Schematic_Futur_C", "Schematic_5-1_C", "Schematic_Futur_C"), List.of());

        FactoryReport.Progress progress = useCase.report(snapshot).progress();

        assertThat(progress.schematicIds()).containsExactly("Schematic_5-1_C", "Schematic_3-1_C",
                "Research_Sulfur_LiquidFuel_C", "Research_Mycelia_ResidualFuel_C", "Schematic_Alternate_Plastic1_C");
        assertThat(progress.highestTier()).isEqualTo(5);
        assertThat(progress.milestonesBought()).isEqualTo(1);
        assertThat(progress.milestonesTotal()).isEqualTo(1);
        assertThat(progress.mamResearchCount()).isEqualTo(2);
        assertThat(progress.alternateRecipeIds()).containsExactly(RECYCLED_PLASTIC);
    }

    @Test
    void counts_the_unknown_schematics_once_each() {
        FactorySnapshot snapshot = new FactorySnapshot(List.of("Schematic_Futur_C", "Schematic_Futur_C",
                "Schematic_Autre_C", "Schematic_3-1_C"), List.of());

        FactoryReport report = useCase.report(snapshot);

        assertThat(report.ignored().unknownSchematics()).isEqualTo(2);
        assertThat(report.progress().schematicIds()).containsExactly("Schematic_3-1_C");
        assertThat(report.progress().highestTier()).isEqualTo(3);
    }

    @Test
    void gives_no_tier_when_no_milestone_is_bought() {
        FactorySnapshot snapshot = new FactorySnapshot(List.of("Research_Sulfur_LiquidFuel_C"), List.of());

        FactoryReport.Progress progress = useCase.report(snapshot).progress();

        assertThat(progress.highestTier()).isNull();
        assertThat(progress.milestonesBought()).isZero();
        assertThat(progress.milestonesTotal()).isZero();
        assertThat(progress.mamResearchCount()).isEqualTo(1);
    }

    // --- Catalogue écrit à la main : ce que la fixture ne porte pas (machine à puissance variable, palier à moitié)

    private static CatalogSource handMade() {
        Item ore = new Item(ItemId.of("Desc_Ore_C"), "Minerai", ItemForm.SOLID, 1, false, true);
        Item plate = new Item(ItemId.of("Desc_Plate_C"), "Plaque", ItemForm.SOLID, 2, false, true);
        Machine converter = new Machine(MachineId.of("Build_Converter_C"), "Convertisseur", 0);
        Recipe conversion = new Recipe(RecipeId.of("Recipe_Conversion_C"), "Conversion", converter.id(), 6,
                List.of(ItemAmount.of("Desc_Ore_C", 1)), List.of(ItemAmount.of("Desc_Plate_C", 1)), false, Set.of(),
                new PowerRange(100, 400), false);
        List<Schematic> schematics = List.of(
                milestone("Jalon_2a_C", 2, false), milestone("Jalon_2b_C", 2, false),
                milestone("Jalon_3_C", 3, false), milestone("Jalon_FICSMAS_C", 8, true));
        GameCatalog catalog = new GameCatalog(List.of(ore, plate), List.of(converter), List.of(conversion), schematics);
        return new CatalogSource() {
            @Override
            public GameCatalog catalog() {
                return catalog;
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
    }

    private static Schematic milestone(String id, int tier, boolean event) {
        return new Schematic(SchematicId.of(id), id, SchematicType.MILESTONE, tier, Set.of(), Set.of(), event, false);
    }

    @Test
    void takes_the_two_bounds_of_a_variable_power_machine_to_the_clock_law() {
        FactoryReportUseCase custom = new FactoryReportUseCase(handMade());
        SnapshotMachine converter = producing("Build_Converter_C", "Recipe_Conversion_C", 1.0, 1.0);

        FactoryReport.Power power = custom.report(new FactorySnapshot(List.of(), List.of(converter))).power();

        assertThat(power.consumedMinMW()).isCloseTo(100, within(TOLERANCE));
        assertThat(power.consumedMaxMW()).isCloseTo(400, within(TOLERANCE));
        assertThat(power.consumedAverageMW()).isCloseTo(250, within(TOLERANCE));

        SnapshotMachine overclocked = producing("Build_Converter_C", "Recipe_Conversion_C", 2.0, 0.5);
        FactoryReport.Power scaled = custom.report(new FactorySnapshot(List.of(), List.of(overclocked))).power();
        assertThat(scaled.consumedMinMW()).isCloseTo(nominalPower(100, 2.0) * 0.5, within(TOLERANCE));
        assertThat(scaled.consumedMaxMW()).isCloseTo(nominalPower(400, 2.0) * 0.5, within(TOLERANCE));
    }

    @Test
    void reports_a_half_bought_tier_with_its_bought_and_total_milestones_and_ignores_event_milestones() {
        FactoryReportUseCase custom = new FactoryReportUseCase(handMade());
        FactorySnapshot snapshot = new FactorySnapshot(List.of("Jalon_2a_C", "Jalon_FICSMAS_C"), List.of());

        FactoryReport.Progress progress = custom.report(snapshot).progress();

        assertThat(progress.highestTier()).isEqualTo(2);
        assertThat(progress.milestonesBought()).isEqualTo(1);
        assertThat(progress.milestonesTotal()).isEqualTo(2);
        assertThat(progress.schematicIds()).containsExactly("Jalon_2a_C", "Jalon_FICSMAS_C");
    }
}
