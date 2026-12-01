package com.satisfactorycopilot.app.factory;

import com.satisfactorycopilot.app.api.dto.FactoryReportDto;
import com.satisfactorycopilot.app.api.dto.FactorySnapshotDto;
import com.satisfactorycopilot.application.assistant.InvalidAssistantRequestException;
import com.satisfactorycopilot.application.factory.FactoryReport;
import com.satisfactorycopilot.application.factory.FactorySnapshot;
import com.satisfactorycopilot.application.factory.Position;
import com.satisfactorycopilot.application.factory.SnapshotMachine;
import com.satisfactorycopilot.application.factory.Stack;
import com.satisfactorycopilot.application.planning.FieldError;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

/**
 * Copie fidèle entre les DTO du relevé et du tableau et les types du cas d'usage (D-114, D-115). Le sens inverse, du
 * tableau reçu d'un client vers le tableau du cas d'usage, sert à l'assistant (D-133).
 */
public final class FactoryReportMapper {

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

    // --- Sens inverse : le tableau d'un client vers celui du cas d'usage (assistant, D-133)

    /**
     * Le tableau reçu d'un client, copié tel quel. Il vient du client : une liste, un bloc ou un id absent est refusé
     * avec son chemin ({@code report.power}), jamais une {@code NullPointerException}. Le contenu n'est pas jugé (un
     * item ou une machine inconnus restent) : le condensé et les outils n'en dépendent pas.
     *
     * @throws InvalidAssistantRequestException {@code INVALID_REQUEST}, avec les 20 premiers champs fautifs
     */
    public static FactoryReport toReport(FactoryReportDto dto) {
        Reader in = new Reader();
        FactoryReport report = null;
        if (in.required(dto, "report") != null) {
            report = new FactoryReport(
                    in.list(dto.balance(), "report.balance", FactoryReportMapper::toBalance),
                    in.list(dto.underused(), "report.underused", FactoryReportMapper::toGroup),
                    in.list(dto.extractors(), "report.extractors", FactoryReportMapper::toExtractor),
                    toPower(in, dto.power(), "report.power"),
                    toUnmeasured(in, dto.unmeasured(), "report.unmeasured"),
                    toProgress(in, dto.progress(), "report.progress"),
                    toIgnored(in, dto.ignored(), "report.ignored"));
        }
        in.throwIfAny();
        return report;
    }

    private static FactoryReport.ItemBalance toBalance(Reader in, FactoryReportDto.ItemBalanceDto b, String path) {
        return new FactoryReport.ItemBalance(in.required(b.itemId(), path + ".itemId"), b.producedPerMinute(),
                b.consumedPerMinute(), b.netPerMinute(), b.productionUnknown());
    }

    private static FactoryReport.UnderusedGroup toGroup(Reader in, FactoryReportDto.UnderusedGroupDto g, String path) {
        return new FactoryReport.UnderusedGroup(g.recipeId(), g.recipeName(),
                in.required(g.machineId(), path + ".machineId"), g.machineName(), g.resourceItemId(), g.lostItemId(),
                g.lostPerMinute(), g.count(), in.list(g.machines(), path + ".machines", FactoryReportMapper::toMachine));
    }

    private static FactoryReport.UnderusedMachine toMachine(Reader in, FactoryReportDto.UnderusedMachineDto m,
                                                            String path) {
        FactorySnapshotDto.PositionDto p = in.required(m.position(), path + ".position");
        Position position = p == null ? null : new Position(in.required(p.x(), path + ".position.x"),
                in.required(p.y(), path + ".position.y"), in.required(p.z(), path + ".position.z"));
        FactoryReport.Cause cause = null;
        if (m.cause() != null) {
            try {
                cause = FactoryReport.Cause.valueOf(m.cause());
            } catch (IllegalArgumentException e) {
                in.fail(path + ".cause", "valeur inconnue : INPUT_MISSING ou OUTPUT_BLOCKED attendu");
            }
        }
        return new FactoryReport.UnderusedMachine(m.productivity(), m.clock(), position, cause, m.causeItemId());
    }

    private static FactoryReport.ExtractorGroup toExtractor(Reader in, FactoryReportDto.ExtractorGroupDto e,
                                                            String path) {
        return new FactoryReport.ExtractorGroup(in.required(e.machineId(), path + ".machineId"), e.machineName(),
                e.resourceItemId(), e.count(), e.underusedCount());
    }

    private static FactoryReport.Power toPower(Reader in, FactoryReportDto.PowerDto p, String path) {
        if (in.required(p, path) == null) {
            return null;
        }
        return new FactoryReport.Power(p.consumedMinMW(), p.consumedMaxMW(), p.consumedAverageMW(), p.clockedMinMW(),
                p.clockedMaxMW(), p.unmeasuredClockedMinMW(), p.unmeasuredClockedMaxMW(), p.producedMW(),
                p.capacityMW(), p.unmeasuredCapacityMW(), p.balanceMW(),
                in.list(p.consumption(), path + ".consumption", (r, c, at) -> new FactoryReport.Consumption(
                        r.required(c.machineId(), at + ".machineId"), c.machineName(), c.count(), c.minMW(), c.maxMW(),
                        c.averageMW())),
                in.list(p.production(), path + ".production", (r, g, at) -> new FactoryReport.Production(
                        r.required(g.machineId(), at + ".machineId"), g.machineName(), g.count(), g.producedMW(),
                        g.capacityMW())));
    }

    private static FactoryReport.Unmeasured toUnmeasured(Reader in, FactoryReportDto.UnmeasuredDto u, String path) {
        if (in.required(u, path) == null) {
            return null;
        }
        return new FactoryReport.Unmeasured(in.list(u.recipes(), path + ".recipes", FactoryReportMapper::toIdCount),
                in.list(u.machines(), path + ".machines", FactoryReportMapper::toIdCount));
    }

    private static FactoryReport.Progress toProgress(Reader in, FactoryReportDto.ProgressDto p, String path) {
        if (in.required(p, path) == null) {
            return null;
        }
        return new FactoryReport.Progress(in.list(p.schematicIds(), path + ".schematicIds", (r, id, at) -> id),
                p.highestTier(), p.milestonesBought(), p.milestonesTotal(), p.mamResearchCount(),
                in.list(p.alternateRecipeIds(), path + ".alternateRecipeIds", (r, id, at) -> id));
    }

    private static FactoryReport.Ignored toIgnored(Reader in, FactoryReportDto.IgnoredDto i, String path) {
        if (in.required(i, path) == null) {
            return null;
        }
        return new FactoryReport.Ignored(
                in.list(i.unknownRecipes(), path + ".unknownRecipes", FactoryReportMapper::toIdCount),
                in.list(i.unknownMachines(), path + ".unknownMachines", FactoryReportMapper::toIdCount),
                i.unknownSchematics(), in.list(i.noRecipe(), path + ".noRecipe", FactoryReportMapper::toIdCount));
    }

    private static FactoryReport.IdCount toIdCount(Reader in, FactoryReportDto.IdCountDto c, String path) {
        return new FactoryReport.IdCount(in.required(c.id(), path + ".id"), c.name(), c.count());
    }

    /** Lit un tableau reçu en gardant les champs fautifs : on les rend tous d'un coup, dans la limite de 20. */
    private static final class Reader {

        private static final int MAX_ERRORS = 20;

        private final List<FieldError> errors = new ArrayList<>();

        void fail(String path, String message) {
            if (errors.size() < MAX_ERRORS) {
                errors.add(new FieldError(path, message));
            }
        }

        /** La valeur, ou null avec une erreur si elle est absente. */
        <T> T required(T value, String path) {
            if (value == null) {
                fail(path, "est obligatoire");
            }
            return value;
        }

        /** Une liste copiée ; absente, elle est une erreur et vaut vide ; un élément nul est une erreur et est sauté. */
        <A, B> List<B> list(List<A> source, String path, Mapping<A, B> mapper) {
            if (source == null) {
                fail(path, "est obligatoire");
                return List.of();
            }
            List<B> copy = new ArrayList<>(source.size());
            for (int i = 0; i < source.size(); i++) {
                A element = source.get(i);
                String at = path + "[" + i + "]";
                if (element == null) {
                    fail(at, "ne doit pas être nul");
                } else {
                    copy.add(mapper.apply(this, element, at));
                }
            }
            return copy;
        }

        void throwIfAny() {
            if (!errors.isEmpty()) {
                throw new InvalidAssistantRequestException(InvalidAssistantRequestException.Kind.INVALID_REQUEST,
                        errors);
            }
        }
    }

    @FunctionalInterface
    private interface Mapping<A, B> {
        B apply(Reader in, A element, String path);
    }
}
