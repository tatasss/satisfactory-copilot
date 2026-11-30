package com.satisfactorycopilot.app.api;

import com.satisfactorycopilot.app.FixtureDocs;
import com.satisfactorycopilot.app.factory.FactoryReportConfiguration;
import com.satisfactorycopilot.application.catalog.CatalogSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** {@code POST /api/factory-reports} : le vrai cas d'usage sur la fixture (D-114, D-121). */
@WebMvcTest(FactoryReportController.class)
@Import({FactoryReportConfiguration.class, ApiExceptionHandler.class, BoundedBodyAdvice.class,
        FactoryReportControllerTest.Fixture.class})
class FactoryReportControllerTest {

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
        return mvc.post().uri("/api/factory-reports").contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }

    private static JsonNode json(MvcTestResult result) throws Exception {
        return JsonMapper.shared().readTree(result.getResponse().getContentAsByteArray());
    }

    private static String machine() {
        return "{\"kind\": \"PRODUCTION\", \"machineId\": \"Build_OilRefinery_C\", \"recipeId\": \"Recipe_Plastic_C\","
                + " \"clock\": 1, \"position\": {\"x\": 1, \"y\": 2, \"z\": 3},"
                + " \"productivity\": 1, \"inputs\": [], \"outputs\": []}";
    }

    @Test
    void a_small_snapshot_gives_its_balance_and_counts_the_unknown_machine_as_ignored() throws Exception {
        MvcTestResult result = post("{\"schematicIds\": [], \"machines\": [" + machine() + ", "
                + "{\"kind\": \"PRODUCTION\", \"machineId\": \"Build_Nope_C\", \"position\": {\"x\": 1, \"y\": 2, \"z\": 3}, \"clock\": 1, \"inputs\": [],"
                + " \"outputs\": []}]}");

        assertThat(result).hasStatusOk();
        JsonNode report = json(result);
        assertThat(report.get("balance")).anySatisfy(b -> {
            assertThat(b.get("itemId").asString()).isEqualTo("Desc_Plastic_C");
            assertThat(b.get("producedPerMinute").asDouble()).isCloseTo(20, within(1e-6));
        });
        assertThat(report.get("ignored").get("unknownMachines")).hasSize(1);
        assertThat(report.get("ignored").get("unknownMachines").get(0).get("id").asString())
                .isEqualTo("Build_Nope_C");
    }

    @Test
    void a_clock_of_zero_is_a_400_naming_the_field() throws Exception {
        MvcTestResult result = post("{\"schematicIds\": [], \"machines\": [{\"kind\": \"PRODUCTION\","
                + " \"machineId\": \"Build_OilRefinery_C\", \"position\": {\"x\": 1, \"y\": 2, \"z\": 3}, \"clock\": 0, \"inputs\": [], \"outputs\": []}]}");

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
        JsonNode problem = json(result);
        assertThat(problem.get("type").asString()).isEqualTo("/problems/invalid-request");
        assertThat(problem.get("errors")).anySatisfy(error ->
                assertThat(error.get("field").asString()).isEqualTo("machines[0].clock"));
    }

    @Test
    void an_absent_clock_is_a_400_saying_the_field_is_required() throws Exception {
        MvcTestResult result = post("{\"schematicIds\": [], \"machines\": [{\"kind\": \"PRODUCTION\","
                + " \"machineId\": \"Build_OilRefinery_C\", \"position\": {\"x\": 1, \"y\": 2, \"z\": 3},"
                + " \"inputs\": [], \"outputs\": []}]}");

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(json(result).get("errors")).anySatisfy(error -> {
            assertThat(error.get("field").asString()).isEqualTo("machines[0].clock");
            assertThat(error.get("message").asString()).isEqualTo("est obligatoire");
        });
    }

    @Test
    void an_absent_position_and_an_absent_coordinate_are_400s_saying_the_field_is_required() throws Exception {
        JsonNode problem = json(post("{\"schematicIds\": [], \"machines\": ["
                + "{\"kind\": \"PRODUCTION\", \"machineId\": \"a\", \"clock\": 1, \"inputs\": [], \"outputs\": []},"
                + "{\"kind\": \"PRODUCTION\", \"machineId\": \"a\", \"clock\": 1, \"position\": {\"x\": 1, \"y\": 2},"
                + " \"inputs\": [{\"itemId\": \"Desc_Plastic_C\"}], \"outputs\": []}]}"));

        assertThat(problem.get("errors")).extracting(e -> e.get("field").asString() + " " + e.get("message").asString())
                .contains("machines[0].position est obligatoire", "machines[1].position.z est obligatoire",
                        "machines[1].inputs[0].count est obligatoire");
    }

    @Test
    void the_report_carries_the_machine_and_recipe_names_and_null_for_an_unknown_id() throws Exception {
        JsonNode report = json(post("{\"schematicIds\": [], \"machines\": [" + machine() + ", "
                + "{\"kind\": \"PRODUCTION\", \"machineId\": \"Build_Nope_C\", \"clock\": 1,"
                + " \"position\": {\"x\": 1, \"y\": 2, \"z\": 3}, \"inputs\": [], \"outputs\": []}]}"));

        JsonNode unknown = report.get("ignored").get("unknownMachines").get(0);
        assertThat(unknown.get("id").asString()).isEqualTo("Build_Nope_C");
        assertThat(unknown.get("name").isNull()).isTrue();
    }

    @Test
    void absent_inputs_and_outputs_are_refused_not_defaulted() throws Exception {
        JsonNode problem = json(post("{\"schematicIds\": [], \"machines\": [{\"kind\": \"PRODUCTION\","
                + " \"machineId\": \"Build_OilRefinery_C\", \"position\": {\"x\": 1, \"y\": 2, \"z\": 3}, \"clock\": 1}]}"));

        assertThat(problem.get("errors")).extracting(e -> e.get("field").asString())
                .contains("machines[0].inputs", "machines[0].outputs");
    }

    @Test
    void malformed_json_and_a_wrong_type_are_handled_like_for_plans() throws Exception {
        MvcTestResult malformed = post("{\"machines\": [");
        assertThat(malformed).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(json(malformed).get("detail").asString()).contains("illisible");

        MvcTestResult wrongType = post("{\"schematicIds\": [], \"machines\": [{\"kind\": \"PRODUCTION\","
                + " \"machineId\": \"x\", \"position\": {\"x\": 1, \"y\": 2, \"z\": 3}, \"clock\": \"vite\", \"inputs\": [], \"outputs\": []}]}");
        assertThat(wrongType).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(json(wrongType).get("errors").get(0).get("field").asString()).isEqualTo("machines[0].clock");
    }

    @Test
    void a_declared_content_length_above_16_mb_is_a_413_without_reading_the_body() throws Exception {
        byte[] body = "{}".getBytes(StandardCharsets.UTF_8);
        MvcTestResult result = mvc.post().uri("/api/factory-reports").contentType(MediaType.APPLICATION_JSON)
                .header("Content-Length", String.valueOf(17 * 1024 * 1024)).content(body).exchange();

        assertTooLarge(result);
    }

    private static void assertTooLarge(MvcTestResult result) throws Exception {
        assertThat(result).hasStatus(HttpStatus.CONTENT_TOO_LARGE)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
        JsonNode problem = json(result);
        assertThat(problem.get("type").asString()).isEqualTo("/problems/payload-too-large");
        assertThat(problem.get("detail").asString()).isEqualTo("Le relevé d'usine dépasse 16 Mo.");
    }

    @Test
    void the_hand_written_snapshot_gives_the_main_lines_of_the_report() throws Exception {
        String body;
        try (var in = getClass().getResourceAsStream("/factory-snapshot-sample.json")) {
            body = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }

        MvcTestResult result = post(body);

        assertThat(result).hasStatusOk();
        JsonNode report = json(result);
        // Une raffinerie à l'arrêt, sortie pleine, dans le groupe sous-utilisé de la recette.
        JsonNode group = report.get("underused").get(0);
        assertThat(group.get("recipeId").asString()).isEqualTo("Recipe_Plastic_C");
        assertThat(group.get("count").asInt()).isEqualTo(1);
        assertThat(group.get("recipeName").asString()).isNotBlank();
        assertThat(group.get("machineName").asString()).isNotBlank();
        assertThat(group.get("machines").get(0).get("cause").asString()).isEqualTo("OUTPUT_BLOCKED");
        assertThat(group.get("lostPerMinute").asDouble()).isCloseTo(20, within(1e-6));
        // Foreuse hors eau : sa production n'est pas lue.
        assertThat(report.get("balance")).anySatisfy(b -> {
            if (b.get("itemId").asString().equals("Desc_LiquidOil_C")) {
                assertThat(b.get("productionUnknown").asBoolean()).isTrue();
            }
        });
        assertThat(report.get("extractors")).hasSize(2);
        assertThat(report.get("power").get("producedMW").asDouble()).isCloseTo(75, within(1e-6));
        assertThat(report.get("power").get("consumedAverageMW").asDouble()).isGreaterThan(4);
        assertThat(report.get("ignored").get("unknownMachines").get(0).get("id").asString())
                .isEqualTo("Build_Inconnue_C");
        assertThat(report.get("ignored").get("noRecipe")).hasSize(1);
        assertThat(report.get("ignored").get("unknownSchematics").asInt()).isEqualTo(1);
        assertThat(report.get("progress").get("schematicIds")).hasSize(2);
        assertThat(report.get("progress").get("alternateRecipeIds").get(0).asString())
                .isEqualTo("Recipe_Alternate_Plastic_1_C");
    }
}
