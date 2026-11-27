package com.satisfactorycopilot.app.planning;

import com.satisfactorycopilot.solver.ProductionPlanner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Le solveur n'a aucune annotation Spring : il est déclaré ici comme bean (D-26). */
@Configuration(proxyBeanMethods = false)
public class PlanningConfiguration {

    @Bean
    ProductionPlanner productionPlanner() {
        return new ProductionPlanner();
    }
}
