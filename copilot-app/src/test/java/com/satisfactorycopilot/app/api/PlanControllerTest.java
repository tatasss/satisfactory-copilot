package com.satisfactorycopilot.app.api;

import com.satisfactorycopilot.app.FixtureDocs;
import com.satisfactorycopilot.application.catalog.CatalogSource;
import com.satisfactorycopilot.app.planning.PlanningConfiguration;
import com.satisfactorycopilot.app.planning.PlanningService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** Passe par le vrai {@link PlanningService} et le vrai solveur, sur la fixture (D-26). */
@WebMvcTest(PlanController.class)
@Import({PlanningService.class, PlanningConfiguration.class, PlanControllerTest.Fixture.class})
class PlanControllerTest {

    @TestConfiguration(proxyBeanMethods = false)
    static class Fixture {
        @Bean
        CatalogSource catalogSource() {
            return FixtureDocs.catalogSource();
        }
    }

    @Autowired
    MockMvcTester mvc;

    private MvcTestResult post(String body) {
        return mvc.post().uri("/api/plans").contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }

    @Test
    void heavy_oil_residue_gives_one_refinery_step_crude_oil_and_sinked_plastic() {
        // 20 m³/min de résidus : Recipe_Plastic_C (3 m³ de pétrole → 2 plastiques + 1 m³ de résidus en 6 s) tourne
        // sur 2 raffineries à 100 % : 60 m³/min de pétrole, 40 plastiques/min au Sink × 75 points, 2 × 30 MW.
        MvcTestResult result = post("""
                {"targets": [{"itemId": "Desc_HeavyOilResidue_C", "ratePerMinute": 20}]}
                """);

        assertThat(result).hasStatusOk().bodyJson().isStrictlyEqualTo("""
                {
                  "targets": [{
                    "id": "target:Desc_HeavyOilResidue_C",
                    "item": {"id": "Desc_HeavyOilResidue_C", "name": "Résidus de pétrole lourd", "form": "LIQUID"},
                    "ratePerMinute": 20.0
                  }],
                  "rawResources": [{
                    "id": "source:Desc_LiquidOil_C",
                    "item": {"id": "Desc_LiquidOil_C", "name": "Pétrole brut", "form": "LIQUID"},
                    "ratePerMinute": 60.0
                  }],
                  "byProducts": [{
                    "id": "surplus:Desc_Plastic_C",
                    "item": {"id": "Desc_Plastic_C", "name": "Plastique", "form": "SOLID"},
                    "ratePerMinute": 40.0,
                    "sinkPointsPerMinute": 3000.0
                  }],
                  "steps": [{
                    "id": "recipe:Recipe_Plastic_C",
                    "recipe": {"id": "Recipe_Plastic_C", "name": "Plastique", "alternate": false},
                    "machine": {"id": "Build_OilRefinery_C", "name": "Raffinerie"},
                    "machines": {"exact": 2.0, "rounded": 2, "clockPercent": 100.0},
                    "powerMW": {"min": 60.0, "max": 60.0},
                    "inputs": [
                      {"item": {"id": "Desc_LiquidOil_C", "name": "Pétrole brut", "form": "LIQUID"}, "ratePerMinute": 60.0}
                    ],
                    "outputs": [
                      {"item": {"id": "Desc_Plastic_C", "name": "Plastique", "form": "SOLID"}, "ratePerMinute": 40.0},
                      {"item": {"id": "Desc_HeavyOilResidue_C", "name": "Résidus de pétrole lourd", "form": "LIQUID"},
                       "ratePerMinute": 20.0}
                    ]
                  }],
                  "edges": [
                    {"from": "source:Desc_LiquidOil_C", "to": "recipe:Recipe_Plastic_C", "item": "Desc_LiquidOil_C", "ratePerMinute": 60.0},
                    {"from": "recipe:Recipe_Plastic_C", "to": "target:Desc_HeavyOilResidue_C", "item": "Desc_HeavyOilResidue_C", "ratePerMinute": 20.0},
                    {"from": "recipe:Recipe_Plastic_C", "to": "surplus:Desc_Plastic_C", "item": "Desc_Plastic_C", "ratePerMinute": 40.0}
                  ],
                  "summary": {
                    "machines": {"exact": 2.0, "rounded": 2},
                    "powerMW": {"clocked": {"min": 60.0, "max": 60.0}, "atFullClock": {"min": 60.0, "max": 60.0}},
                    "sinkPointsPerMinute": 3000.0
                  }
                }
                """);
    }

    @Test
    void every_edge_end_is_exactly_one_node_of_the_four_lists() {
        MvcTestResult result = post("""
                {"targets": [{"itemId": "Desc_HeavyOilResidue_C", "ratePerMinute": 20}]}
                """);
        JsonNode body = JsonMapper.shared().readTree(result.getResponse().getContentAsByteArray());

        Set<String> nodes = new HashSet<>();
        for (String list : new String[] {"targets", "rawResources", "byProducts", "steps"}) {
            body.get(list).forEach(node -> assertThat(nodes.add(node.get("id").asString()))
                    .as("id unique %s", node.get("id")).isTrue());
        }
        assertThat(body.get("edges")).isNotEmpty();
        body.get("edges").forEach(edge -> {
            assertThat(nodes).contains(edge.get("from").asString(), edge.get("to").asString());
        });
    }
}
