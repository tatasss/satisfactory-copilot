package com.satisfactorycopilot.app.planning;

import com.satisfactorycopilot.app.api.dto.BottleneckDto;
import com.satisfactorycopilot.app.api.dto.InfeasibleDto;
import com.satisfactorycopilot.app.api.dto.ItemDto;
import com.satisfactorycopilot.app.api.dto.ItemRateDto;
import com.satisfactorycopilot.app.api.dto.MachineRefDto;
import com.satisfactorycopilot.app.api.dto.PlanResponse;
import com.satisfactorycopilot.app.api.dto.PlanResponse.ByProductDto;
import com.satisfactorycopilot.app.api.dto.PlanResponse.EdgeDto;
import com.satisfactorycopilot.app.api.dto.PlanResponse.MachinesDto;
import com.satisfactorycopilot.app.api.dto.PlanResponse.MachinesSummaryDto;
import com.satisfactorycopilot.app.api.dto.PlanResponse.NodeRateDto;
import com.satisfactorycopilot.app.api.dto.PlanResponse.PowerDto;
import com.satisfactorycopilot.app.api.dto.PlanResponse.PowerSummaryDto;
import com.satisfactorycopilot.app.api.dto.PlanResponse.RecipeRefDto;
import com.satisfactorycopilot.app.api.dto.PlanResponse.StepDto;
import com.satisfactorycopilot.app.api.dto.PlanResponse.SummaryDto;
import com.satisfactorycopilot.application.planning.InfeasibleExplanation;
import com.satisfactorycopilot.application.planning.StepOrder;
import com.satisfactorycopilot.application.planning.UnboundedExplanation;
import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.domain.ItemRate;
import com.satisfactorycopilot.domain.PowerRange;
import com.satisfactorycopilot.domain.RecipeId;
import com.satisfactorycopilot.solver.Bottleneck;
import com.satisfactorycopilot.solver.FlowGraph;
import com.satisfactorycopilot.solver.Infeasible;
import com.satisfactorycopilot.solver.Plan;
import com.satisfactorycopilot.solver.RecipeUsage;
import com.satisfactorycopilot.solver.Unbounded;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** {@link Plan} (ou {@link Infeasible}) du solveur → réponse de l'API, noms dénormalisés depuis le catalogue (D-19, D-20). */
public final class PlanMapper {

    static final String RECIPE = "recipe:";
    static final String SOURCE = "source:";
    static final String TARGET = "target:";
    static final String SURPLUS = "surplus:";

    private PlanMapper() {
    }

    /** @param mode mode de la demande, après défaut ({@code FIXED} ou {@code MAXIMISE}) */
    public static PlanResponse toResponse(GameCatalog catalog, Plan plan, String mode) {
        List<NodeRateDto> targets = plan.targets().entrySet().stream()
                .map(e -> new NodeRateDto(TARGET + e.getKey().value(), item(catalog, e.getKey()),
                        e.getValue().perMinute()))
                .toList();
        // L'eau synthétique est une étape (sa recette), pas une ressource brute : elle n'est pas dans extraction.
        List<NodeRateDto> rawResources = plan.extraction().entrySet().stream()
                .filter(e -> e.getValue().perMinute() > 0)
                .map(e -> new NodeRateDto(SOURCE + e.getKey().value(), item(catalog, e.getKey()),
                        e.getValue().perMinute()))
                .toList();
        List<ByProductDto> byProducts = plan.surplus().values().stream()
                .map(s -> new ByProductDto(SURPLUS + s.item().value(), item(catalog, s.item()), s.rate().perMinute(),
                        s.sinkPointsPerMinute()))
                .toList();

        Map<RecipeId, RecipeUsage> usages = plan.recipes().stream()
                .collect(Collectors.toMap(u -> u.recipe().id(), Function.identity()));
        List<RecipeId> order = StepOrder.of(plan.recipes().stream().map(u -> u.recipe().id()).toList(),
                plan.graph().edges());
        List<StepDto> steps = order.stream().map(id -> step(catalog, usages.get(id))).toList();

        List<EdgeDto> edges = plan.graph().edges().stream()
                .map(e -> new EdgeDto(nodeId(e.from()), nodeId(e.to()), e.item().value(), e.rate().perMinute()))
                .toList();

        long rounded = plan.recipes().stream().mapToLong(RecipeUsage::roundedMachines).sum();
        SummaryDto summary = new SummaryDto(new MachinesSummaryDto(plan.machines(), rounded),
                new PowerSummaryDto(power(plan.power().clocked()), power(plan.power().atFullClock())),
                plan.sinkPointsPerMinute());
        return new PlanResponse(mode, plan.scale(), bottlenecks(catalog, plan.bottlenecks()), targets, rawResources,
                byProducts, steps, edges, summary);
    }

    /** {@link Infeasible} du solveur → extensions du 422, {@code detail} d'{@link InfeasibleExplanation} (D-22). */
    public static InfeasibleDto toInfeasible(GameCatalog catalog, Infeasible infeasible, String mode) {
        return toInfeasible(catalog, infeasible, mode, InfeasibleExplanation.of(catalog, infeasible));
    }

    /** Idem, avec un {@code detail} déjà construit (recherches du MAM manquantes comprises, D-112). */
    public static InfeasibleDto toInfeasible(GameCatalog catalog, Infeasible infeasible, String mode, String detail) {
        return new InfeasibleDto(infeasible.reason().name(), infeasible.lambda(),
                bottlenecks(catalog, infeasible.bottlenecks()),
                items(catalog, infeasible.unreachableTargets()), items(catalog, infeasible.missingSources()),
                infeasible.partial().map(plan -> toResponse(catalog, plan, mode)).orElse(null), detail);
    }

    /** {@link Unbounded} du solveur → 422 {@code /problems/unbounded-plan}, avec un {@code detail} français (D-73). */
    public static UnboundedPlanException toUnbounded(GameCatalog catalog, Unbounded unbounded) {
        return new UnboundedPlanException(items(catalog, unbounded.targets()),
                UnboundedExplanation.of(catalog, unbounded));
    }

    private static List<BottleneckDto> bottlenecks(GameCatalog catalog, List<Bottleneck> bottlenecks) {
        return bottlenecks.stream().map(b -> new BottleneckDto(b.kind().name(), item(catalog, b.item()))).toList();
    }

    private static List<ItemDto> items(GameCatalog catalog, List<ItemId> ids) {
        return ids.stream().map(id -> item(catalog, id)).toList();
    }

    private static StepDto step(GameCatalog catalog, RecipeUsage usage) {
        var recipe = usage.recipe();
        return new StepDto(RECIPE + recipe.id().value(),
                new RecipeRefDto(recipe.id().value(), recipe.name(), recipe.alternate()),
                MachineRefDto.of(catalog.machine(recipe.machine()).orElseThrow()),
                new MachinesDto(usage.machines(), usage.roundedMachines(), usage.clockPercent()),
                power(usage.clockedPower()),
                rates(catalog, recipe.ingredientRates(), usage.machines()),
                rates(catalog, recipe.productRates(), usage.machines()));
    }

    /** Débits bruts d'une étape : débit d'une machine à 100 % × nombre exact de machines (D-20). */
    private static List<ItemRateDto> rates(GameCatalog catalog, List<ItemRate> perMachine, double machines) {
        return perMachine.stream()
                .map(r -> new ItemRateDto(item(catalog, r.item()), r.rate().perMinute() * machines))
                .toList();
    }

    private static PowerDto power(PowerRange range) {
        return new PowerDto(range.minMW(), range.maxMW());
    }

    private static ItemDto item(GameCatalog catalog, ItemId id) {
        // Le catalogue est cohérent et le plan n'utilise que ses items : orElseThrow ne peut échouer que sur un bug.
        return ItemDto.of(catalog.item(id).orElseThrow());
    }

    static String nodeId(FlowGraph.Node node) {
        return switch (node) {
            case FlowGraph.RecipeNode(RecipeId recipe) -> RECIPE + recipe.value();
            case FlowGraph.SourceNode(ItemId item) -> SOURCE + item.value();
            case FlowGraph.TargetNode(ItemId item) -> TARGET + item.value();
            case FlowGraph.SurplusNode(ItemId item) -> SURPLUS + item.value();
        };
    }
}
