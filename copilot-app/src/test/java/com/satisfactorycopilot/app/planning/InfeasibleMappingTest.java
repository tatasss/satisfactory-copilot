package com.satisfactorycopilot.app.planning;

import com.satisfactorycopilot.application.planning.InfeasibleExplanation;
import com.satisfactorycopilot.app.FixtureDocs;
import com.satisfactorycopilot.app.api.dto.BottleneckDto;
import com.satisfactorycopilot.app.api.dto.InfeasibleDto;
import com.satisfactorycopilot.app.api.dto.ItemDto;
import com.satisfactorycopilot.app.api.dto.PlanRequestDto;
import com.satisfactorycopilot.app.api.dto.TargetDto;
import com.satisfactorycopilot.application.catalog.CatalogSource;
import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.solver.Bottleneck;
import com.satisfactorycopilot.solver.Infeasible;
import com.satisfactorycopilot.solver.Plan;
import com.satisfactorycopilot.solver.ProductionPlanner;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Un plan partiel (λ > 0) n'est pas atteignable avec la fixture : on reconstruit un {@link Infeasible} autour d'un
 * vrai plan réussi, que son invariant accepte (λ = scale du plan = 1).
 */
class InfeasibleMappingTest {

    private static final ItemId LIQUID_OIL = ItemId.of("Desc_LiquidOil_C");

    private final CatalogSource source = FixtureDocs.catalogSource();
    private final GameCatalog catalog = source.catalog();

    private Plan realPlan() {
        PlanningService service = new PlanningService(source, new ProductionPlanner());
        var request = service.toPlanRequest(new PlanRequestDto(
                List.of(new TargetDto("Desc_HeavyOilResidue_C", 20.0)), null, null));
        return (Plan) new ProductionPlanner().plan(catalog, request);
    }

    @Test
    void a_partial_plan_is_mapped_with_the_schema_of_the_200_response() {
        Plan plan = realPlan();
        Infeasible infeasible = new Infeasible(Infeasible.Reason.LP_INFEASIBLE, List.of(), List.of(), "cap reached",
                plan.scale(), Optional.of(plan), List.of(new Bottleneck(Bottleneck.Kind.CAP, LIQUID_OIL)));

        InfeasibleDto dto = PlanMapper.toInfeasible(catalog, infeasible, "FIXED", InfeasibleExplanation.of(catalog, infeasible));

        assertThat(dto.reason()).isEqualTo("LP_INFEASIBLE");
        assertThat(dto.scale()).isEqualTo(1.0);
        assertThat(dto.partialPlan()).isEqualTo(PlanMapper.toResponse(catalog, plan, "FIXED"));
        assertThat(dto.bottlenecks()).containsExactly(new BottleneckDto("CAP",
                new ItemDto("Desc_LiquidOil_C", "Pétrole brut", ItemDto.Form.LIQUID)));
        assertThat(dto.detail())
                .isEqualTo("Objectif atteignable à 100 % : l'extraction de Pétrole brut atteint son plafond.");
    }

    @Test
    void the_reachable_share_is_rounded_down_so_it_is_never_overstated() {
        Plan plan = realPlan();
        Plan scaled = new Plan(plan.recipes(), plan.targets(), plan.extraction(), plan.surplus(),
                plan.sinkPointsPerMinute(), plan.power(), plan.machines(), plan.graph(), plan.objectives(), 0.6399,
                plan.bottlenecks());
        Infeasible infeasible = new Infeasible(Infeasible.Reason.LP_INFEASIBLE, List.of(), List.of(), "",
                0.6399, Optional.of(scaled), List.of());

        assertThat(PlanMapper.toInfeasible(catalog, infeasible, "FIXED", InfeasibleExplanation.of(catalog, infeasible)).detail()).isEqualTo("Objectif atteignable à 63 %.");
    }

    @Test
    void a_share_hit_by_floating_point_noise_is_not_lowered_by_one_point() {
        // 0,29 × 100 = 28,999999999999996 en double : le pourcentage annoncé doit rester 29 %.
        Plan plan = realPlan();
        Plan scaled = new Plan(plan.recipes(), plan.targets(), plan.extraction(), plan.surplus(),
                plan.sinkPointsPerMinute(), plan.power(), plan.machines(), plan.graph(), plan.objectives(), 0.29,
                plan.bottlenecks());
        Infeasible infeasible = new Infeasible(Infeasible.Reason.LP_INFEASIBLE, List.of(), List.of(), "",
                0.29, Optional.of(scaled), List.of());

        assertThat(PlanMapper.toInfeasible(catalog, infeasible, "FIXED", InfeasibleExplanation.of(catalog, infeasible)).detail()).isEqualTo("Objectif atteignable à 29 %.");
    }

    @Test
    void an_item_locked_by_the_progression_is_named_as_such() {
        // Le plastique a une recette (milestone 5-1), mais le palier 4 ne la débloque pas.
        ItemId plastic = ItemId.of("Desc_Plastic_C");
        Infeasible infeasible = new Infeasible(Infeasible.Reason.UNREACHABLE, List.of(plastic), List.of(plastic),
                "", 0, Optional.empty(), List.of());

        assertThat(PlanMapper.toInfeasible(catalog, infeasible, "FIXED", InfeasibleExplanation.of(catalog, infeasible)).detail()).isEqualTo(
                "Objectif inatteignable : seules des recettes ni débloquées par le palier ou une recherche du MAM"
                        + " cochée, ni cochées parmi les alternatives produisent Plastique.");
    }
}
