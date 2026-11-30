package com.satisfactorycopilot.app.api;

import com.satisfactorycopilot.app.FixtureDocs;
import com.satisfactorycopilot.application.catalog.CatalogSource;
import com.satisfactorycopilot.app.planning.PlanningConfiguration;
import com.satisfactorycopilot.app.planning.PlanningService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Erreurs de {@code POST /api/plans} en ProblemDetail (D-22), avec le vrai service et le vrai solveur. */
@WebMvcTest(PlanController.class)
@Import({PlanningService.class, PlanningConfiguration.class, ApiExceptionHandler.class, PlanErrorsTest.Fixture.class})
class PlanErrorsTest {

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

    private static JsonNode json(MvcTestResult result) throws Exception {
        return JsonMapper.shared().readTree(result.getResponse().getContentAsByteArray());
    }

    private static String target(String item, String rate) {
        return "{\"itemId\": " + item + ", \"ratePerMinute\": " + rate + "}";
    }

    private static final String HOR = "\"Desc_HeavyOilResidue_C\"";

    /** Une ligne par règle de la requête : corps, type, champ en chemin JSON, fragment du message français. */
    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', textBlock = """
            targets absent              | {}                                                                                     | invalid-request   | targets                  | au moins un objectif
            targets vide                | {"targets": []}                                                                        | invalid-request   | targets                  | au moins un objectif
            objectif nul                | {"targets": [null]}                                                                    | invalid-request   | targets[0]               | ne doit pas être nul
            itemId absent               | {"targets": [{"ratePerMinute": 1}]}                                                    | invalid-request   | targets[0].itemId        | obligatoire
            itemId blanc                | {"targets": [{"itemId": " ", "ratePerMinute": 1}]}                                     | invalid-request   | targets[0].itemId        | obligatoire
            itemId en double            | {"targets": [{"itemId": "Desc_Plastic_C", "ratePerMinute": 1}, {"itemId": "Desc_Plastic_C", "ratePerMinute": 2}]} | invalid-request | targets[1].itemId | en double
            débit absent                | {"targets": [{"itemId": "Desc_Plastic_C"}]}                                            | invalid-request   | targets[0].ratePerMinute | obligatoire
            débit nul                   | {"targets": [{"itemId": "Desc_Plastic_C", "ratePerMinute": 0}]}                        | invalid-request   | targets[0].ratePerMinute | doit être > 0
            débit négatif               | {"targets": [{"itemId": "Desc_Plastic_C", "ratePerMinute": -3}]}                       | invalid-request   | targets[0].ratePerMinute | doit être > 0
            débit sous le minimum       | {"targets": [{"itemId": "Desc_Plastic_C", "ratePerMinute": 1e-7}]}                     | invalid-request   | targets[0].ratePerMinute | minimum de 1e-6 /min
            débit au-delà du maximum    | {"targets": [{"itemId": "Desc_HeavyOilResidue_C", "ratePerMinute": 1e10}]}             | invalid-request   | targets[0].ratePerMinute | maximum de 1e9 /min
            débit énorme fini           | {"targets": [{"itemId": "Desc_HeavyOilResidue_C", "ratePerMinute": 1e30}]}             | invalid-request   | targets[0].ratePerMinute | maximum de 1e9 /min
            débit infini                | {"targets": [{"itemId": "Desc_Plastic_C", "ratePerMinute": 1e400}]}                    | invalid-request   | targets[0].ratePerMinute | fini
            débit pas un nombre         | {"targets": [{"itemId": "Desc_Plastic_C", "ratePerMinute": "beaucoup"}]}               | invalid-request   | targets[0].ratePerMinute | type
            alternative nulle           | {"targets": [{"itemId": "Desc_Plastic_C", "ratePerMinute": 1}], "alternateRecipeIds": [null]} | invalid-request | alternateRecipeIds[0] | ne doit pas être nul
            alternative vide            | {"targets": [{"itemId": "Desc_Plastic_C", "ratePerMinute": 1}], "alternateRecipeIds": [""]} | invalid-request | alternateRecipeIds[0] | obligatoire
            alternative blanche         | {"targets": [{"itemId": "Desc_Plastic_C", "ratePerMinute": 1}], "alternateRecipeIds": ["  "]} | invalid-request | alternateRecipeIds[0] | obligatoire
            alternative en double       | {"targets": [{"itemId": "Desc_Plastic_C", "ratePerMinute": 1}], "alternateRecipeIds": ["Recipe_Alternate_Plastic_1_C", "Recipe_Alternate_Plastic_1_C"]} | invalid-request | alternateRecipeIds[1] | en double
            palier négatif              | {"targets": [{"itemId": "Desc_Plastic_C", "ratePerMinute": 1}], "tier": -1}            | invalid-request   | tier                     | entre 0 et 9
            palier trop haut            | {"targets": [{"itemId": "Desc_Plastic_C", "ratePerMinute": 1}], "tier": 10}            | invalid-request   | tier                     | entre 0 et 9
            palier décimal              | {"targets": [{"itemId": "Desc_Plastic_C", "ratePerMinute": 1}], "tier": 9.5}           | invalid-request   | tier                     | type
            propriété inconnue          | {"targets": [{"itemId": "Desc_Plastic_C", "ratePerMinute": 1}], "criteria": []}        | invalid-request   | criteria                 | inconnue
            mode inconnu                | {"targets": [{"itemId": "Desc_Plastic_C", "ratePerMinute": 1}], "mode": "MAX"}         | invalid-request   | mode                     | FIXED ou MAXIMISE
            mode pas un texte           | {"targets": [{"itemId": "Desc_Plastic_C", "ratePerMinute": 1}], "mode": []}            | invalid-request   | mode                     | type
            plafond nul                 | {"targets": [{"itemId": "Desc_Plastic_C", "ratePerMinute": 1}], "resourceLimits": [null]} | invalid-request | resourceLimits[0]        | ne doit pas être nul
            plafond sans item           | {"targets": [{"itemId": "Desc_Plastic_C", "ratePerMinute": 1}], "resourceLimits": [{"ratePerMinute": 1}]} | invalid-request | resourceLimits[0].itemId | obligatoire
            plafond sans débit          | {"targets": [{"itemId": "Desc_Plastic_C", "ratePerMinute": 1}], "resourceLimits": [{"itemId": "Desc_LiquidOil_C"}]} | invalid-request | resourceLimits[0].ratePerMinute | obligatoire
            plafond négatif             | {"targets": [{"itemId": "Desc_Plastic_C", "ratePerMinute": 1}], "resourceLimits": [{"itemId": "Desc_LiquidOil_C", "ratePerMinute": -1}]} | invalid-request | resourceLimits[0].ratePerMinute | ≥ 0
            plafond au-delà du maximum  | {"targets": [{"itemId": "Desc_Plastic_C", "ratePerMinute": 1}], "resourceLimits": [{"itemId": "Desc_LiquidOil_C", "ratePerMinute": 2e6}]} | invalid-request | resourceLimits[0].ratePerMinute | maximum de 1e6 /min
            plafond en double           | {"targets": [{"itemId": "Desc_Plastic_C", "ratePerMinute": 1}], "resourceLimits": [{"itemId": "Desc_LiquidOil_C", "ratePerMinute": 1}, {"itemId": "Desc_LiquidOil_C", "ratePerMinute": 2}]} | invalid-request | resourceLimits[1].itemId | en double
            propriété inconnue en plafond | {"targets": [{"itemId": "Desc_Plastic_C", "ratePerMinute": 1}], "resourceLimits": [{"itemId": "Desc_LiquidOil_C", "ratePerMinute": 1, "max": 2}]} | invalid-request | resourceLimits[0].max | inconnue
            plafond sur un item inconnu | {"targets": [{"itemId": "Desc_Plastic_C", "ratePerMinute": 1}], "resourceLimits": [{"itemId": "Desc_Nope_C", "ratePerMinute": 1}]} | unknown-reference | resourceLimits[0].itemId | Desc_Nope_C
            plafond sur un produit      | {"targets": [{"itemId": "Desc_Plastic_C", "ratePerMinute": 1}], "resourceLimits": [{"itemId": "Desc_Plastic_C", "ratePerMinute": 1}]} | unknown-reference | resourceLimits[0].itemId | plafonnable
            propriété inconnue imbriquée | {"targets": [{"itemId": "Desc_Plastic_C", "ratePerMinute": 1, "cap": 3}]}             | invalid-request   | targets[0].cap           | inconnue
            item inconnu                | {"targets": [{"itemId": "Desc_Nope_C", "ratePerMinute": 1}]}                           | unknown-reference | targets[0].itemId        | Desc_Nope_C
            alternative inconnue        | {"targets": [{"itemId": "Desc_Plastic_C", "ratePerMinute": 1}], "alternateRecipeIds": ["Recipe_Nope_C"]} | unknown-reference | alternateRecipeIds[0] | Recipe_Nope_C
            recette non alternative     | {"targets": [{"itemId": "Desc_Plastic_C", "ratePerMinute": 1}], "alternateRecipeIds": ["Recipe_Plastic_C"]} | unknown-reference | alternateRecipeIds[0] | pas une recette alternative
            schematicIds avec tier      | {"targets": [{"itemId": "Desc_Plastic_C", "ratePerMinute": 1}], "schematicIds": ["Schematic_5-1_C"], "tier": 5} | invalid-request | schematicIds | pas des deux
            schematicIds avec MAM       | {"targets": [{"itemId": "Desc_Plastic_C", "ratePerMinute": 1}], "schematicIds": [], "mamResearchIds": ["Research_Sulfur_LiquidFuel_C"]} | invalid-request | schematicIds | pas des deux
            schematicIds nul            | {"targets": [{"itemId": "Desc_Plastic_C", "ratePerMinute": 1}], "schematicIds": [null]} | invalid-request | schematicIds[0] | ne doit pas être nul
            recherche du MAM nulle      | {"targets": [{"itemId": "Desc_Plastic_C", "ratePerMinute": 1}], "mamResearchIds": [null]} | invalid-request | mamResearchIds[0] | ne doit pas être nul
            recherche du MAM en double  | {"targets": [{"itemId": "Desc_Plastic_C", "ratePerMinute": 1}], "mamResearchIds": ["Research_Sulfur_LiquidFuel_C", "Research_Sulfur_LiquidFuel_C"]} | invalid-request | mamResearchIds[1] | en double
            recherche du MAM inconnue   | {"targets": [{"itemId": "Desc_Plastic_C", "ratePerMinute": 1}], "mamResearchIds": ["Research_Nope_C"]} | unknown-reference | mamResearchIds[0] | Research_Nope_C
            recherche du MAM non proposée | {"targets": [{"itemId": "Desc_Plastic_C", "ratePerMinute": 1}], "mamResearchIds": ["Schematic_5-1_C"]} | unknown-reference | mamResearchIds[0] | pas une recherche du MAM proposée
            """)
    void each_request_rule_gives_a_400_naming_the_field(String rule, String body, String type, String field,
                                                         String message) throws Exception {
        MvcTestResult result = post(body);

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
        JsonNode problem = json(result);
        assertThat(problem.get("type").asString()).isEqualTo("/problems/" + type);
        assertThat(problem.get("status").asInt()).isEqualTo(400);
        assertThat(problem.get("title").asString()).isNotBlank();
        assertThat(problem.get("errors")).anySatisfy(error -> {
            assertThat(error.get("field").asString()).isEqualTo(field);
            assertThat(error.get("message").asString()).contains(message);
        });
    }

    @Test
    void malformed_json_is_an_invalid_request() throws Exception {
        MvcTestResult result = post("{\"targets\": [");

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        JsonNode problem = json(result);
        assertThat(problem.get("type").asString()).isEqualTo("/problems/invalid-request");
        assertThat(problem.get("detail").asString()).contains("illisible");
        assertThat(problem.get("errors").isArray()).isTrue();
    }

    /** Corps illisible sans champ fautif : le message dit pourquoi, au lieu d'un « JSON malformé » trompeur. */
    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', textBlock = """
            corps absent      | ''                              | absent
            corps null        | null                            | absent
            tableau           | []                              | objet JSON
            nombre            | 5                               | objet JSON
            JSON tronqué      | '{"targets": ['                 | JSON malformé
            """)
    void an_unreadable_body_says_why(String rule, String body, String reason) throws Exception {
        MvcTestResult result = post(body);

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        JsonNode problem = json(result);
        assertThat(problem.get("type").asString()).isEqualTo("/problems/invalid-request");
        assertThat(problem.get("title").asString()).isEqualTo("Requête invalide");
        assertThat(problem.get("detail").asString()).contains(reason);
    }

    @Test
    void a_number_too_long_to_read_is_reported_as_such() throws Exception {
        JsonNode problem = json(post("{\"targets\": [" + target(HOR, "1".repeat(1500)) + "]}"));

        assertThat(problem.get("type").asString()).isEqualTo("/problems/invalid-request");
        assertThat(problem.get("detail").asString()).contains("limites");
    }

    @Test
    void a_long_unknown_property_name_is_not_echoed_in_full() throws Exception {
        String name = "x".repeat(300);
        MvcTestResult result = post("{\"targets\": [" + target(HOR, "1") + "], \"" + name + "\": 1}");

        JsonNode problem = json(result);
        assertThat(problem.get("errors").get(0).get("field").asString()).hasSizeLessThanOrEqualTo(101).endsWith("…");
        assertThat(result.getResponse().getContentAsString()).doesNotContain(name);
    }

    /** Erreurs propres à Spring MVC : même contrat que les nôtres (D-22), type typé, titre et détail français. */
    @Test
    void spring_mvc_errors_are_french_typed_problem_details() throws Exception {
        assertSpringProblem(mvc.get().uri("/api/plans").exchange(), HttpStatus.METHOD_NOT_ALLOWED,
                "/problems/method-not-allowed", "Méthode non autorisée");
        assertSpringProblem(mvc.post().uri("/api/plans").contentType(MediaType.TEXT_PLAIN).content("x").exchange(),
                HttpStatus.UNSUPPORTED_MEDIA_TYPE, "/problems/unsupported-media-type",
                "Type de contenu non pris en charge");
        assertSpringProblem(mvc.post().uri("/api/plans").contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.APPLICATION_XML).content("{}").exchange(),
                HttpStatus.NOT_ACCEPTABLE, "/problems/not-acceptable", "Format de réponse non disponible");
        assertSpringProblem(mvc.get().uri("/api/nope").exchange(), HttpStatus.NOT_FOUND, "/problems/not-found",
                "Ressource introuvable");
    }

    private static void assertSpringProblem(MvcTestResult result, HttpStatus status, String type, String title)
            throws Exception {
        assertThat(result).hasStatus(status);
        JsonNode problem = json(result);
        assertThat(problem.get("type").asString()).isEqualTo(type);
        assertThat(problem.get("title").asString()).isEqualTo(title);
        // Le détail est français, sans le message anglais de Spring.
        assertThat(problem.get("detail").asString()).doesNotContain("not supported").doesNotContain("No static")
                .doesNotContain("Acceptable");
    }

    @Test
    void several_broken_rules_are_all_reported() throws Exception {
        JsonNode problem = json(post("{\"targets\": [" + target(HOR, "0") + ", " + target("null", "1") + "], \"tier\": 12}"));

        assertThat(problem.get("errors")).extracting(e -> e.get("field").asString())
                .containsExactlyInAnyOrder("targets[0].ratePerMinute", "targets[1].itemId", "tier");
    }

    @Test
    void plastic_alone_is_infeasible_because_heavy_oil_residue_cannot_stay_in_surplus() throws Exception {
        // Recipe_Plastic_C rejette des résidus de pétrole lourd, fluide donc non sinkable, que rien ne consomme.
        MvcTestResult result = post("{\"targets\": [" + target("\"Desc_Plastic_C\"", "20") + "]}");

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson().isLenientlyEqualTo("""
                        {
                          "type": "/problems/infeasible-plan",
                          "status": 422,
                          "reason": "LP_INFEASIBLE",
                          "scale": 0.0,
                          "bottlenecks": [{
                            "kind": "FORBIDDEN_SURPLUS",
                            "item": {"id": "Desc_HeavyOilResidue_C", "name": "Résidus de pétrole lourd", "form": "LIQUID"}
                          }],
                          "unreachableTargets": [],
                          "missingSources": [],
                          "partialPlan": null
                        }
                        """);
        JsonNode problem = json(result);
        assertThat(problem.has("partialPlan")).as("partialPlan présent, à null").isTrue();
        assertThat(problem.get("detail").asString())
                .isEqualTo("Objectif inatteignable : aucun surplus de Résidus de pétrole lourd n'est permis.");
    }

    @Test
    void the_largest_accepted_rate_is_answered_by_the_solver_not_by_a_500() throws Exception {
        // 1e9 m³/min de résidus dépasse de loin le pétrole de la carte : plan partiel, jamais l'erreur interne due au
        // garde-fou de débit du solveur (revue Dylan Dog).
        MvcTestResult result = post("{\"targets\": [" + target(HOR, "1e9") + "]}");

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(json(result).get("reason").asString()).isEqualTo("LP_INFEASIBLE");
    }

    @Test
    void rubber_is_unreachable_because_no_recipe_produces_it() throws Exception {
        MvcTestResult result = post("{\"targets\": [" + target("\"Desc_Rubber_C\"", "10") + "]}");

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT).bodyJson().isLenientlyEqualTo("""
                {
                  "type": "/problems/infeasible-plan",
                  "reason": "UNREACHABLE",
                  "scale": 0.0,
                  "bottlenecks": [],
                  "unreachableTargets": [{"id": "Desc_Rubber_C", "name": "Caoutchouc", "form": "SOLID"}],
                  "missingSources": [{"id": "Desc_Rubber_C", "name": "Caoutchouc", "form": "SOLID"}],
                  "partialPlan": null
                }
                """);
        assertThat(json(result).get("detail").asString())
                .isEqualTo("Objectif inatteignable : aucune recette ne produit Caoutchouc.");
    }

    @Test
    void a_fixed_target_above_its_limit_gives_the_partial_plan_with_its_own_scale() throws Exception {
        // 30 m³/min de pétrole ne donnent que 10 des 20 m³/min de résidus voulus : λ = 0,5.
        MvcTestResult result = post("{\"targets\": [" + target(HOR, "20") + "], \"resourceLimits\": ["
                + target("\"Desc_LiquidOil_C\"", "30") + "]}");

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT).bodyJson().isLenientlyEqualTo("""
                {
                  "type": "/problems/infeasible-plan",
                  "bottlenecks": [{"kind": "CAP", "item": {"id": "Desc_LiquidOil_C"}}],
                  "partialPlan": {
                    "mode": "FIXED",
                    "bottlenecks": [{"kind": "CAP", "item": {"id": "Desc_LiquidOil_C"}}]
                  }
                }
                """);
        JsonNode problem = json(result);
        double scale = problem.get("scale").asDouble();
        assertThat(scale).isCloseTo(0.5, within(1e-3));
        assertThat(problem.get("partialPlan").get("scale").asDouble()).isEqualTo(scale);
        assertThat(problem.get("partialPlan").get("targets").get(0).get("ratePerMinute").asDouble())
                .isCloseTo(10.0, within(1e-3));
    }

    @Test
    void a_zero_limit_on_the_only_source_gives_no_partial_plan() throws Exception {
        JsonNode problem = json(post("{\"targets\": [" + target(HOR, "20") + "], \"resourceLimits\": ["
                + target("\"Desc_LiquidOil_C\"", "0") + "]}"));

        assertThat(problem.get("type").asString()).isEqualTo("/problems/infeasible-plan");
        assertThat(problem.get("scale").asDouble()).isZero();
        assertThat(problem.get("partialPlan").isNull()).isTrue();
    }

    @Test
    void maximise_with_nothing_limiting_the_target_is_an_unbounded_plan() throws Exception {
        // L'eau sort d'une recette sans ingrédient (D-09) : aucun plafond ne borne λ.
        MvcTestResult result = post("{\"targets\": [" + target("\"Desc_Water_C\"", "1")
                + "], \"mode\": \"MAXIMISE\"}");

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson().isLenientlyEqualTo("""
                        {
                          "type": "/problems/unbounded-plan",
                          "title": "Production illimitée",
                          "status": 422,
                          "unboundedTargets": [{"id": "Desc_Water_C", "name": "Eau", "form": "LIQUID"}]
                        }
                        """);
        JsonNode problem = json(result);
        assertThat(problem.get("detail").asString()).contains("Eau").contains("mode FIXED")
                .doesNotContain("ajouter dans resourceLimits");
    }
}
