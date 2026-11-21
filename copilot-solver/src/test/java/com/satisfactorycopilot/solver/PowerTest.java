package com.satisfactorycopilot.solver;

import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.PowerRange;
import com.satisfactorycopilot.domain.Progression;
import com.satisfactorycopilot.domain.Rate;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static com.satisfactorycopilot.solver.Fixture.id;
import static com.satisfactorycopilot.solver.Fixture.of;
import static com.satisfactorycopilot.solver.LexicographicTest.recipes;
import static com.satisfactorycopilot.solver.ProductionPlannerTest.ironChain;
import static com.satisfactorycopilot.solver.ProductionPlannerTest.maxima;
import static com.satisfactorycopilot.solver.ProductionPlannerTest.plan;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Puissance (étape 3, T4) : base du critère (W-01) et puissance de la proposition cadencée (W-02). */
class PowerTest {

    /** Steady : 1 Ore → 1 Ingot en 2 s à 10 MW fixes. Pulse : la même, à puissance variable [0, 30] MW (moyenne 15). */
    static GameCatalog steadyAndPulse() {
        return new Fixture().raw("Ore").solid("Ingot", 2)
                .recipe("Recipe_Steady_C", 2, of("Ore", 1), of("Ingot", 1)).power("Recipe_Steady_C", 10)
                .recipe("Recipe_Pulse_C", 2, of("Ore", 1), of("Ingot", 1)).powerRange("Recipe_Pulse_C", 0, 30)
                .build();
    }

    static PlanRequest thirtyIngots(PowerBasis basis) {
        return PlanRequest.of(Map.of(id("Ingot"), Rate.perMinute(30)), Progression.of(), maxima("Ore", 1000))
                .withCriteria(Criterion.POWER).withPowerBasis(basis);
    }

    @Test
    void the_power_basis_decides_between_a_steady_and_a_variable_machine() {
        // MIN : Pulse (0 < 10) ; AVERAGE : Steady (10 < 15) ; MAX : Steady (10 < 30).
        assertThat(recipes(plan(steadyAndPulse(), thirtyIngots(PowerBasis.MIN)))).containsExactly("Recipe_Pulse_C");
        assertThat(recipes(plan(steadyAndPulse(), thirtyIngots(PowerBasis.AVERAGE)))).containsExactly("Recipe_Steady_C");
        assertThat(recipes(plan(steadyAndPulse(), thirtyIngots(PowerBasis.MAX)))).containsExactly("Recipe_Steady_C");
    }

    @Test
    void the_power_objective_is_measured_in_the_basis() {
        Plan plan = plan(steadyAndPulse(), thirtyIngots(PowerBasis.MIN));

        assertThat(plan.objectives().get(0).value()).isZero();
        assertThat(plan.power().atFullClock()).isEqualTo(new PowerRange(0, 30));
    }

    @Test
    void the_plan_reports_the_lp_power_and_the_lower_clocked_power() {
        // 50 plaques/min : 2,5 fonderies et 2,5 presses → 3 + 3 machines à 83,3334 %, 4 MW chacune.
        Plan plan = plan(ironChain().build(), PlanRequest.of(Map.of(id("Plate"), Rate.perMinute(50)), Progression.of(),
                maxima("Ore", 1000)));

        assertThat(plan.power().atFullClock()).isEqualTo(new PowerRange(20, 20));
        double clocked = 6 * 4 * Math.pow(0.833334, 1.321928);
        assertThat(plan.power().clocked().minMW()).isCloseTo(clocked, within(1e-9));
        assertThat(plan.power().clocked().average()).isLessThan(plan.power().atFullClock().average());
    }
}
