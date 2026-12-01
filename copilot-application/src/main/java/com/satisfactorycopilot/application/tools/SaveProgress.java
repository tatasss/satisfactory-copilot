package com.satisfactorycopilot.application.tools;

import java.util.List;

/**
 * Progression d'une sauvegarde que {@link CopilotTools#planProduction(java.util.Map, SaveProgress)} impose au plan
 * (D-130, D-138). Elle vit avec l'outil qui la lit : le paquet de l'assistant dépend de {@code tools}, pas l'inverse.
 *
 * @param schematicIds       schematics achetés, tels que le rapport d'usine les donne (D-122)
 * @param alternateRecipeIds recettes alternatives possédées, passées comme {@code alternateRecipeIds} (D-34)
 */
public record SaveProgress(List<String> schematicIds, List<String> alternateRecipeIds) {

    public SaveProgress {
        schematicIds = List.copyOf(schematicIds);
        alternateRecipeIds = List.copyOf(alternateRecipeIds);
    }
}
