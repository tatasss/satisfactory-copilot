package com.satisfactorycopilot.application.factory;

import com.satisfactorycopilot.application.planning.FieldError;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowable;

class FactorySnapshotValidatorTest {

    private static SnapshotMachine production() {
        return new SnapshotMachine("PRODUCTION", "Build_OilRefinery_C", "Recipe_Plastic_C", null, 1.0, 0.8,
                new Position(0, 0, 0), List.of(), List.of(), null, null);
    }

    private static FactorySnapshot snapshot(SnapshotMachine... machines) {
        return new FactorySnapshot(List.of("Schematic_5-1_C"), List.of(machines));
    }

    /** Copie modifiable d une machine, pour changer un seul champ par test. */
    private static final class Edit {
        String kind = "PRODUCTION";
        String machineId = "Build_OilRefinery_C";
        double clock = 1.0;
        Double productivity = 0.8;
        List<Stack> inputs = List.of();
        List<Stack> outputs = List.of();
        Double capacityMW;
        Double instantMW;
        Position position = new Position(0, 0, 0);

        SnapshotMachine build() {
            return new SnapshotMachine(kind, machineId, "Recipe_Plastic_C", null, clock, productivity,
                    position, inputs, outputs, capacityMW, instantMW);
        }
    }

    private static SnapshotMachine machine(Consumer<Edit> change) {
        Edit edit = new Edit();
        change.accept(edit);
        return edit.build();
    }

    private static List<FieldError> errorsOf(FactorySnapshot snapshot) {
        Throwable thrown = catchThrowable(() -> FactorySnapshotValidator.validate(snapshot));
        assertThat(thrown).isInstanceOf(InvalidFactorySnapshotException.class);
        return ((InvalidFactorySnapshotException) thrown).errors();
    }

    private static void assertRejected(FactorySnapshot snapshot, String field, String messagePart) {
        assertThat(errorsOf(snapshot)).anySatisfy(e -> {
            assertThat(e.field()).isEqualTo(field);
            assertThat(e.message()).contains(messagePart);
        });
    }

    @Test
    void accepts_a_well_formed_snapshot() {
        assertThatCode(() -> FactorySnapshotValidator.validate(snapshot(production()))).doesNotThrowAnyException();
    }

    @Test
    void accepts_an_empty_factory() {
        assertThatCode(() -> FactorySnapshotValidator.validate(new FactorySnapshot(List.of(), List.of())))
                .doesNotThrowAnyException();
    }

    @Test
    void accepts_unknown_ids_since_the_catalog_is_not_consulted() {
        SnapshotMachine unknown = machine(e -> e.machineId = "Build_Inconnue_C");
        assertThatCode(() -> FactorySnapshotValidator.validate(
                new FactorySnapshot(List.of("Schematic_Inconnu_C"), List.of(unknown)))).doesNotThrowAnyException();
    }

    @Test
    void rejects_null_lists() {
        assertRejected(new FactorySnapshot(null, List.of()), "schematicIds", "obligatoire");
        assertRejected(new FactorySnapshot(List.of(), null), "machines", "obligatoire");
    }

    @Test
    void reports_both_missing_lists_together() {
        assertThat(errorsOf(new FactorySnapshot(null, null))).extracting(FieldError::field)
                .containsExactly("schematicIds", "machines");
    }

    @Test
    void rejects_a_blank_or_null_schematic_id_with_its_index() {
        List<String> ids = new ArrayList<>(List.of("Schematic_5-1_C", " "));
        ids.add(null);
        assertThat(errorsOf(new FactorySnapshot(ids, List.of()))).extracting(FieldError::field)
                .containsExactly("schematicIds[1]", "schematicIds[2]");
    }

    @Test
    void rejects_more_than_fifty_thousand_machines() {
        List<SnapshotMachine> machines = Collections.nCopies(FactorySnapshotValidator.MAX_MACHINES + 1, production());
        assertRejected(new FactorySnapshot(List.of(), machines), "machines", "50000");
    }

    @Test
    void accepts_exactly_fifty_thousand_machines() {
        List<SnapshotMachine> machines = Collections.nCopies(FactorySnapshotValidator.MAX_MACHINES, production());
        assertThatCode(() -> FactorySnapshotValidator.validate(new FactorySnapshot(List.of(), machines)))
                .doesNotThrowAnyException();
    }

    @Test
    void rejects_a_null_machine() {
        List<SnapshotMachine> machines = new ArrayList<>();
        machines.add(null);
        assertRejected(new FactorySnapshot(List.of(), machines), "machines[0]", "nul");
    }

    @Test
    void rejects_a_missing_or_unknown_kind() {
        assertRejected(snapshot(machine(e -> e.kind = null)), "machines[0].kind", "obligatoire");
        assertRejected(snapshot(production(), machine(e -> e.kind = "ROBOT")), "machines[1].kind", "ROBOT");
    }

    @Test
    void rejects_a_blank_machine_id() {
        assertRejected(snapshot(machine(e -> e.machineId = " ")), "machines[0].machineId", "obligatoire");
    }

    @Test
    void rejects_a_clock_outside_zero_exclusive_to_two_and_a_half() {
        for (double clock : new double[]{0.0, -1.0, 2.5000001, Double.NaN, Double.POSITIVE_INFINITY}) {
            assertRejected(snapshot(machine(e -> e.clock = clock)), "machines[0].clock", "");
        }
    }

    @Test
    void accepts_the_clock_bounds_of_the_game() {
        for (double clock : new double[]{0.01, 1.0, 2.5}) {
            assertThatCode(() -> FactorySnapshotValidator.validate(snapshot(machine(e -> e.clock = clock))))
                    .doesNotThrowAnyException();
        }
    }

    @Test
    void rejects_a_productivity_outside_zero_to_one_point_zero_five() {
        for (double productivity : new double[]{-0.01, 1.0500001, Double.NaN, Double.NEGATIVE_INFINITY}) {
            assertRejected(snapshot(machine(e -> e.productivity = productivity)), "machines[0].productivity", "");
        }
    }

    @Test
    void accepts_a_missing_productivity_meaning_unmeasured() {
        assertThatCode(() -> FactorySnapshotValidator.validate(snapshot(machine(e -> e.productivity = null))))
                .doesNotThrowAnyException();
    }

    @Test
    void brings_a_productivity_above_one_back_to_one_and_leaves_the_others_alone() {
        FactorySnapshot checked = FactorySnapshotValidator.validate(snapshot(
                machine(e -> e.productivity = 1.05),
                machine(e -> e.productivity = 0.5),
                machine(e -> e.productivity = null)));
        assertThat(checked.machines()).extracting(SnapshotMachine::productivity).containsExactly(1.0, 0.5, null);
    }

    @Test
    void rejects_null_stack_lists() {
        assertRejected(snapshot(machine(e -> e.inputs = null)), "machines[0].inputs", "obligatoire");
        assertRejected(snapshot(machine(e -> e.outputs = null)), "machines[0].outputs", "obligatoire");
    }

    @Test
    void rejects_a_negative_or_non_finite_stack_count_with_its_path() {
        assertRejected(snapshot(machine(e ->
                e.inputs = List.of(new Stack("Desc_IronPlate_C", 3), new Stack("Desc_Wire_C", -1)))),
                "machines[0].inputs[1].count", "-1");
        assertRejected(snapshot(machine(e -> e.outputs = List.of(new Stack("Desc_Wire_C", Double.NaN)))),
                "machines[0].outputs[0].count", "");
    }

    @Test
    void accepts_a_stack_with_a_zero_count() {
        assertThatCode(() -> FactorySnapshotValidator.validate(snapshot(machine(e ->
                e.inputs = List.of(new Stack("Desc_IronPlate_C", 0)))))).doesNotThrowAnyException();
    }

    @Test
    void rejects_a_stack_without_item_and_a_null_stack() {
        List<Stack> stacks = new ArrayList<>();
        stacks.add(new Stack(" ", 1));
        stacks.add(null);
        assertThat(errorsOf(snapshot(machine(e -> e.inputs = stacks)))).extracting(FieldError::field)
                .containsExactly("machines[0].inputs[0].itemId", "machines[0].inputs[1]");
    }

    @Test
    void rejects_negative_or_non_finite_powers() {
        assertRejected(snapshot(machine(e -> {
            e.kind = "GENERATION";
            e.capacityMW = -5.0;
        })), "machines[0].capacityMW", "-5");
        assertRejected(snapshot(machine(e -> {
            e.kind = "CONSUMER";
            e.instantMW = Double.POSITIVE_INFINITY;
        })), "machines[0].instantMW", "");
    }

    @Test
    void rejects_a_power_above_one_million_megawatts_and_accepts_that_bound() {
        assertRejected(snapshot(machine(e -> {
            e.kind = "GENERATION";
            e.capacityMW = FactorySnapshotValidator.MAX_POWER_MW + 1;
        })), "machines[0].capacityMW", "1000000");
        assertRejected(snapshot(machine(e -> {
            e.kind = "CONSUMER";
            e.instantMW = 1e300;
        })), "machines[0].instantMW", "1000000");
        assertThatCode(() -> FactorySnapshotValidator.validate(snapshot(machine(e -> {
            e.kind = "GENERATION";
            e.capacityMW = FactorySnapshotValidator.MAX_POWER_MW;
        })))).doesNotThrowAnyException();
    }

    @Test
    void requires_a_position() {
        assertRejected(snapshot(machine(e -> e.position = null)), "machines[0].position", "obligatoire");
    }

    @Test
    void rejects_a_non_finite_coordinate_with_its_axis() {
        assertThat(errorsOf(snapshot(machine(e -> e.position = new Position(Double.NaN, 0, Double.POSITIVE_INFINITY)))))
                .extracting(FieldError::field).containsExactly("machines[0].position.x", "machines[0].position.z");
        assertRejected(snapshot(machine(e -> e.position = new Position(0, Double.NEGATIVE_INFINITY, 0))),
                "machines[0].position.y", "fini");
    }

    @Test
    void reports_all_the_errors_together_with_their_machine_index() {
        assertThat(errorsOf(snapshot(
                machine(e -> e.clock = 0),
                production(),
                machine(e -> {
                    e.kind = "inconnu";
                    e.productivity = 2.0;
                })))).extracting(FieldError::field)
                .containsExactly("machines[0].clock", "machines[2].kind", "machines[2].productivity");
    }

    @Test
    void stops_listing_errors_after_a_hundred_to_bound_the_response() {
        SnapshotMachine bad = machine(e -> e.clock = 0);
        List<FieldError> errors = errorsOf(new FactorySnapshot(List.of(), Collections.nCopies(500, bad)));
        assertThat(errors).hasSize(FactorySnapshotValidator.MAX_ERRORS + 1);
        assertThat(errors.getLast().message()).contains("omises");
    }
}
