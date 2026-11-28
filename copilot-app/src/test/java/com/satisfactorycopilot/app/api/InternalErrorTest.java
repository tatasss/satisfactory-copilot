package com.satisfactorycopilot.app.api;

import com.satisfactorycopilot.app.FixtureDocs;
import com.satisfactorycopilot.application.catalog.CatalogSource;
import com.satisfactorycopilot.app.planning.PlanningService;
import com.satisfactorycopilot.solver.ProductionPlanner;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/** Seul test à solveur simulé (D-26) : une anomalie du solveur devient un 500 sans détail interne. */
@WebMvcTest(PlanController.class)
@Import({PlanningService.class, ApiExceptionHandler.class, InternalErrorTest.Fixture.class})
class InternalErrorTest {

    @TestConfiguration(proxyBeanMethods = false)
    static class Fixture {
        @Bean
        CatalogSource catalogSource() {
            return FixtureDocs.catalogSource();
        }
    }

    @Autowired
    MockMvcTester mvc;

    @MockitoBean
    ProductionPlanner planner;

    @Test
    void a_solver_anomaly_is_a_generic_500_without_leaking_its_message() {
        when(planner.plan(any(), any())).thenThrow(new IllegalStateException("verifier rejected plan: secret-detail"));

        MvcTestResult result = mvc.post().uri("/api/plans").contentType(MediaType.APPLICATION_JSON)
                .content("{\"targets\": [{\"itemId\": \"Desc_Plastic_C\", \"ratePerMinute\": 1}]}").exchange();

        assertThat(result).hasStatus(HttpStatus.INTERNAL_SERVER_ERROR)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result).bodyText().doesNotContain("secret-detail").doesNotContain("IllegalStateException")
                .doesNotContain("verifier");
        assertThat(result).bodyJson().isLenientlyEqualTo("""
                {"type": "/problems/internal-error", "status": 500}
                """);
    }
}
