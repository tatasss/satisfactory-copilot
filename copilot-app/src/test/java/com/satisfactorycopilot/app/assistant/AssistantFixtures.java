package com.satisfactorycopilot.app.assistant;

import java.util.List;
import java.util.stream.Collectors;

/** JSON de rapport et de question pour les tests de l'assistant. */
public final class AssistantFixtures {

    private AssistantFixtures() {
    }

    public static String json(List<String> values) {
        return values.stream().map(value -> "\"" + value + "\"").collect(Collectors.joining(",", "[", "]"));
    }

    /** Un rapport d'usine vide, avec la progression donnée. */
    public static String reportJson(List<String> schematicIds, List<String> alternateRecipeIds) {
        return """
                {"balance": [], "underused": [], "extractors": [],
                 "power": {"consumedMinMW": 0, "consumedMaxMW": 0, "consumedAverageMW": 0, "clockedMinMW": 0,
                           "clockedMaxMW": 0, "unmeasuredClockedMinMW": 0, "unmeasuredClockedMaxMW": 0,
                           "producedMW": 0, "capacityMW": 0, "unmeasuredCapacityMW": 0, "balanceMW": 0,
                           "consumption": [], "production": []},
                 "unmeasured": {"recipes": [], "machines": []},
                 "progress": {"schematicIds": %s, "highestTier": null, "milestonesBought": 0, "milestonesTotal": 0,
                              "mamResearchCount": 0, "alternateRecipeIds": %s},
                 "ignored": {"unknownRecipes": [], "unknownMachines": [], "unknownSchematics": 0, "noRecipe": []}}
                """.formatted(json(schematicIds), json(alternateRecipeIds));
    }

    /** Le corps d'une question avec un rapport vide, sans historique. */
    public static String requestJson(String question) {
        return "{\"report\": " + reportJson(List.of(), List.of()) + ", \"question\": \"" + question + "\"}";
    }
}
