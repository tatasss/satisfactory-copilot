package com.satisfactorycopilot.app.factory;

import com.satisfactorycopilot.app.api.dto.FactoryReportDto;
import com.satisfactorycopilot.app.api.dto.FactorySnapshotDto;
import com.satisfactorycopilot.application.factory.FactoryReport;
import com.satisfactorycopilot.application.factory.FactorySnapshot;
import com.satisfactorycopilot.application.factory.Position;
import com.satisfactorycopilot.application.factory.SnapshotMachine;
import com.satisfactorycopilot.application.factory.Stack;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

/** Copie fidèle entre les DTO du relevé et du tableau et les types du cas d'usage (D-114, D-115). */
final class FactoryReportMapper {

    private FactoryReportMapper() {
    }

    /**
     * Le relevé reçu, {@code null} permis partout : la validation du cas d'usage dit ce qui manque. Un nombre
     * obligatoire absent devient {@code NaN}, que le cas d'usage refuse ; {@link #absentNumbers} dit lesquels.
     */
    static FactorySnapshot toSnapshot(FactorySnapshotDto dto) {
        return new FactorySnapshot(dto.schematicIds(), list(dto.machines(), FactoryReportMapper::toMachine));
    }

    private static SnapshotMachine toMachine(FactorySnapshotDto.MachineDto m) {
        return new SnapshotMachine(m.kind(), m.machineId(), m.recipeId(), m.resourceItemId(), number(m.clock()),
                m.productivity(), toPosition(m.position()), list(m.inputs(), FactoryReportMapper::toStack),
                list(m.outputs(), FactoryReportMapper::toStack), m.capacityMW(), m.instantMW());
    }

    private static Position toPosition(FactorySnapshotDto.PositionDto p) {
        return p == null ? null : new Position(number(p.x()), number(p.y()), number(p.z()));
    }

    private static Stack toStack(FactorySnapshotDto.StackDto s) {
        return new Stack(s.itemId(), number(s.count()));
    }

    private static double number(Double value) {
        return value == null ? Double.NaN : value;
    }

    /** Chemins des nombres obligatoires absents du relevé (clock, x, y, z, count), comme dans les erreurs du cas d'usage. */
    static Set<String> absentNumbers(FactorySnapshotDto dto) {
        Set<String> paths = new HashSet<>();
        if (dto.machines() == null) {
            return paths;
        }
        for (int i = 0; i < dto.machines().size(); i++) {
            FactorySnapshotDto.MachineDto m = dto.machines().get(i);
            if (m == null) {
                continue;
            }
            String path = "machines[" + i + "]";
            if (m.clock() == null) {
                paths.add(path + ".clock");
            }
            FactorySnapshotDto.PositionDto p = m.position();
            if (p != null) {
                addIfAbsent(paths, path + ".position.x", p.x());
                addIfAbsent(paths, path + ".position.y", p.y());
                addIfAbsent(paths, path + ".position.z", p.z());
            }
            absentCounts(paths, path + ".inputs", m.inputs());
            absentCounts(paths, path + ".outputs", m.outputs());
        }
        return paths;
    }

    private static void absentCounts(Set<String> paths, String path, List<FactorySnapshotDto.StackDto> stacks) {
        if (stacks == null) {
            return;
        }
        for (int i = 0; i < stacks.size(); i++) {
            if (stacks.get(i) != null) {
                addIfAbsent(paths, path + "[" + i + "].count", stacks.get(i).count());
            }
        }
    }

    private static void addIfAbsent(Set<String> paths, String path, Double value) {
        if (value == null) {
            paths.add(path);
        }
    }

    /** Liste nulle ou élément nul conservés tels quels : la validation les refuse avec leur chemin. */
    private static <A, B> List<B> list(List<A> source, Function<A, B> mapper) {
        return source == null ? null : source.stream().map(a -> a == null ? null : mapper.apply(a)).toList();
    }

    static FactoryReportDto toDto(FactoryReport r) {
        return new FactoryReportDto(
                r.balance().stream().map(b -> new FactoryReportDto.ItemBalanceDto(b.itemId(), b.producedPerMinute(),
                        b.consumedPerMinute(), b.netPerMinute(), b.productionUnknown())).toList(),
                r.underused().stream().map(FactoryReportMapper::toDto).toList(),
                r.extractors().stream().map(e -> new FactoryReportDto.ExtractorGroupDto(e.machineId(),
                        e.machineName(), e.resourceItemId(), e.count(), e.underusedCount())).toList(),
                toDto(r.power()),
                new FactoryReportDto.UnmeasuredDto(idCounts(r.unmeasured().recipes()),
                        idCounts(r.unmeasured().machines())),
                new FactoryReportDto.ProgressDto(r.progress().schematicIds(), r.progress().highestTier(),
                        r.progress().milestonesBought(), r.progress().milestonesTotal(),
                        r.progress().mamResearchCount(), r.progress().alternateRecipeIds()),
                new FactoryReportDto.IgnoredDto(idCounts(r.ignored().unknownRecipes()),
                        idCounts(r.ignored().unknownMachines()), r.ignored().unknownSchematics(),
                        idCounts(r.ignored().noRecipe())));
    }

    private static FactoryReportDto.UnderusedGroupDto toDto(FactoryReport.UnderusedGroup g) {
        return new FactoryReportDto.UnderusedGroupDto(g.recipeId(), g.recipeName(), g.machineId(), g.machineName(),
                g.resourceItemId(), g.lostItemId(),
                g.lostPerMinute(), g.count(), g.machines().stream().map(m -> new FactoryReportDto.UnderusedMachineDto(
                        m.productivity(), m.clock(),
                        new FactorySnapshotDto.PositionDto(m.position().x(), m.position().y(), m.position().z()),
                        m.cause() == null ? null : m.cause().name(), m.causeItemId())).toList());
    }

    private static FactoryReportDto.PowerDto toDto(FactoryReport.Power p) {
        return new FactoryReportDto.PowerDto(p.consumedMinMW(), p.consumedMaxMW(), p.consumedAverageMW(),
                p.clockedMinMW(), p.clockedMaxMW(), p.unmeasuredClockedMinMW(), p.unmeasuredClockedMaxMW(),
                p.producedMW(), p.capacityMW(), p.unmeasuredCapacityMW(), p.balanceMW(),
                p.consumption().stream().map(c -> new FactoryReportDto.ConsumptionDto(c.machineId(), c.machineName(), c.count(),
                        c.minMW(), c.maxMW(), c.averageMW())).toList(),
                p.production().stream().map(g -> new FactoryReportDto.ProductionDto(g.machineId(), g.machineName(), g.count(),
                        g.producedMW(), g.capacityMW())).toList());
    }

    private static List<FactoryReportDto.IdCountDto> idCounts(List<FactoryReport.IdCount> counts) {
        return counts.stream().map(c -> new FactoryReportDto.IdCountDto(c.id(), c.name(), c.count())).toList();
    }
}
