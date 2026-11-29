package com.satisfactorycopilot.app.api;

import com.satisfactorycopilot.app.FixtureDocs;
import com.satisfactorycopilot.application.catalog.CatalogSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

import static org.assertj.core.api.Assertions.assertThat;

@WebMvcTest({ItemController.class, AlternateRecipeController.class, ResourceController.class,
        MamResearchController.class})
@Import(CatalogReadControllersTest.Fixture.class)
class CatalogReadControllersTest {

    @TestConfiguration(proxyBeanMethods = false)
    static class Fixture {
        @Bean
        CatalogSource catalogSource() {
            return FixtureDocs.catalogSource();
        }
    }

    @Autowired
    MockMvcTester mvc;

    @Test
    void items_lists_every_item_raw_resources_included_sorted_by_french_name() {
        assertThat(mvc.get().uri("/api/items")).hasStatusOk()
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_JSON)
                .bodyJson().isStrictlyEqualTo("""
                        [
                          {"id": "Desc_Rubber_C",          "name": "Caoutchouc",               "form": "SOLID"},
                          {"id": "Desc_LiquidFuel_C",      "name": "Carburant",                "form": "LIQUID"},
                          {"id": "Desc_Water_C",           "name": "Eau",                      "form": "LIQUID"},
                          {"id": "Desc_LiquidOil_C",       "name": "Pétrole brut",             "form": "LIQUID"},
                          {"id": "Desc_Plastic_C",         "name": "Plastique",                "form": "SOLID"},
                          {"id": "Desc_HeavyOilResidue_C", "name": "Résidus de pétrole lourd", "form": "LIQUID"}
                        ]
                        """);
    }

    @Test
    void alternate_recipes_list_only_alternates_with_machine_and_rates_of_one_machine_at_full_clock() {
        // Recipe_Alternate_Plastic_1_C : 12 plastiques en 12 s → 60 /min. Recipe_Plastic_C et l'eau synthétique,
        // non alternatives, sont absentes.
        assertThat(mvc.get().uri("/api/alternate-recipes")).hasStatusOk()
                .bodyJson().isStrictlyEqualTo("""
                        [{
                          "id": "Recipe_Alternate_Plastic_1_C",
                          "name": "Plastique recyclé (alternative)",
                          "machine": {"id": "Build_OilRefinery_C", "name": "Raffinerie"},
                          "outputs": [
                            {"item": {"id": "Desc_Plastic_C", "name": "Plastique", "form": "SOLID"}, "ratePerMinute": 60.0}
                          ]
                        }]
                        """);
    }

    @Test
    void resources_list_the_free_sources_with_their_map_maximum() {
        // Seule source libre de la fixture : le pétrole brut. L'eau sort de sa recette (D-09), le reste est produit.
        assertThat(mvc.get().uri("/api/resources")).hasStatusOk()
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_JSON)
                .bodyJson().isStrictlyEqualTo("""
                        [{
                          "item": {"id": "Desc_LiquidOil_C", "name": "Pétrole brut", "form": "LIQUID"},
                          "mapMaximumPerMinute": 12600.0
                        }]
                        """);
    }

    @Test
    void mam_research_lists_the_offered_research_by_tree_with_the_recipes_it_unlocks() {
        // Catérium absent : sa seule recherche de la fixture ne débloque qu'un équipement fait à l'établi.
        assertThat(mvc.get().uri("/api/mam-research")).hasStatusOk()
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_JSON)
                .bodyJson().isStrictlyEqualTo("""
                        [{
                          "id": "sulfur", "name": "Soufre",
                          "researches": [{
                            "id": "Research_Sulfur_LiquidFuel_C", "name": "Carburant liquide",
                            "recipes": [{"id": "Recipe_LiquidFuel_C", "name": "Carburant", "alternate": false}]
                          }]
                        }, {
                          "id": "mycelia", "name": "Mycélium",
                          "researches": [{
                            "id": "Research_Mycelia_ResidualFuel_C", "name": "Carburant résiduel",
                            "recipes": [{"id": "Recipe_Alternate_ResidualFuel_C",
                                         "name": "Carburant résiduel (alternative)", "alternate": false},
                                        {"id": "Recipe_Alternate_Plastic_1_C",
                                         "name": "Plastique recyclé (alternative)", "alternate": true}]
                          }]
                        }]
                        """);
    }
}
