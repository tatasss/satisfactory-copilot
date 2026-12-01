package com.satisfactorycopilot.app.factory;

import com.satisfactorycopilot.app.FixtureDocs;
import com.satisfactorycopilot.app.api.dto.FactoryReportDto;
import com.satisfactorycopilot.application.assistant.InvalidAssistantRequestException;
import com.satisfactorycopilot.application.factory.FactoryReport;
import com.satisfactorycopilot.application.factory.FactoryReportUseCase;
import com.satisfactorycopilot.application.factory.FactorySnapshot;
import com.satisfactorycopilot.application.factory.Position;
import com.satisfactorycopilot.application.factory.SnapshotMachine;
import com.satisfactorycopilot.application.factory.Stack;
import com.satisfactorycopilot.application.planning.FieldError;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Sens inverse du mappeur : le tableau d'un client redevient celui du cas d'usage (assistant, D-133). */
class FactoryReportMapperTest {

    private static FactoryReport realReport() {
        SnapshotMachine refinery = new SnapshotMachine("PRODUCTION", "Build_OilRefinery_C", "Recipe_Plastic_C", null,
                1.0, 0.5, new Position(100, 200, 300), List.of(new Stack("Desc_LiquidOil_C", 1)), List.of(), null,
                null);
        SnapshotMachine unknown = new SnapshotMachine("PRODUCTION", "Build_Nope_C", null, null, 1.0, 1.0,
                new Position(1, 2, 3), List.of(), List.of(), null, null);
        return new FactoryReportUseCase(FixtureDocs.catalogSource())
                .report(new FactorySnapshot(List.of("Schematic_Nope_C"), List.of(refinery, unknown)));
    }

    @Test
    void a_real_report_goes_to_its_dto_and_back_unchanged() {
        FactoryReport report = realReport();
        assertThat(report.underused()).as("le rapport d'exemple a un groupe sous-utilisé").isNotEmpty();
        assertThat(report.ignored().unknownMachines()).isNotEmpty();

        FactoryReport back = FactoryReportMapper.toReport(FactoryReportMapper.toDto(report));

        assertThat(back).isEqualTo(report);
    }

    @Test
    void a_missing_block_or_list_is_refused_with_its_path() {
        FactoryReportDto dto = FactoryReportMapper.toDto(realReport());
        FactoryReportDto broken = new FactoryReportDto(null, dto.underused(), dto.extractors(), null, dto.unmeasured(),
                dto.progress(), dto.ignored());

        assertThatThrownBy(() -> FactoryReportMapper.toReport(broken))
                .isInstanceOfSatisfying(InvalidAssistantRequestException.class, e -> assertThat(e.errors())
                        .contains(new FieldError("report.balance", "est obligatoire"),
                                new FieldError("report.power", "est obligatoire")));
    }

    @Test
    void a_null_element_an_unknown_cause_and_a_missing_position_are_refused_with_their_index() {
        FactoryReportDto dto = FactoryReportMapper.toDto(realReport());
        FactoryReportDto.UnderusedGroupDto group = dto.underused().getFirst();
        FactoryReportDto.UnderusedGroupDto badGroup = new FactoryReportDto.UnderusedGroupDto(group.recipeId(),
                group.recipeName(), group.machineId(), group.machineName(), group.resourceItemId(), group.lostItemId(),
                group.lostPerMinute(), group.count(), java.util.Arrays.asList(
                new FactoryReportDto.UnderusedMachineDto(0.5, 1, null, "WHATEVER", null), null));
        FactoryReportDto broken = new FactoryReportDto(dto.balance(), List.of(badGroup), dto.extractors(), dto.power(),
                dto.unmeasured(), dto.progress(), dto.ignored());

        assertThatThrownBy(() -> FactoryReportMapper.toReport(broken))
                .isInstanceOfSatisfying(InvalidAssistantRequestException.class, e -> {
                    assertThat(e.kind()).isEqualTo(InvalidAssistantRequestException.Kind.INVALID_REQUEST);
                    assertThat(e.errors()).extracting(FieldError::field).contains(
                            "report.underused[0].machines[0].position", "report.underused[0].machines[0].cause",
                            "report.underused[0].machines[1]");
                });
    }

    @Test
    void a_missing_report_is_refused() {
        assertThatThrownBy(() -> FactoryReportMapper.toReport(null))
                .isInstanceOfSatisfying(InvalidAssistantRequestException.class,
                        e -> assertThat(e.errors()).containsExactly(new FieldError("report", "est obligatoire")));
    }
}
