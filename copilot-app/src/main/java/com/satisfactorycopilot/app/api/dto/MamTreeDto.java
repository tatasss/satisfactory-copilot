package com.satisfactorycopilot.app.api.dto;

import com.satisfactorycopilot.application.catalog.CatalogQueries;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/** Un arbre du MAM et ses recherches proposées (D-95, D-96). */
public record MamTreeDto(
        @Schema(description = "Identifiant stable de l'arbre ; « other » pour une recherche d'un arbre inconnu",
                example = "sulfur")
        String id,
        @Schema(example = "Soufre")
        String name,
        @Schema(description = "Recherches proposées, triées par nom")
        List<MamResearchDto> researches) {

    public static MamTreeDto of(CatalogQueries.MamTreeResearch tree) {
        return new MamTreeDto(tree.tree().id(), tree.tree().label(),
                tree.researches().stream().map(MamResearchDto::of).toList());
    }

    /** Une recherche du MAM proposée, à envoyer dans {@code mamResearchIds}. */
    public record MamResearchDto(
            @Schema(example = "Research_Sulfur_RocketFuel_C")
            String id,
            String name,
            @Schema(description = "Recettes de production qu'elle débloque, triées par nom")
            List<PlanResponse.RecipeRefDto> recipes) {

        static MamResearchDto of(CatalogQueries.MamResearch research) {
            return new MamResearchDto(research.schematic().id().value(), research.schematic().name(),
                    research.recipes().stream()
                            .map(r -> new PlanResponse.RecipeRefDto(r.id().value(), r.name(), r.alternate()))
                            .toList());
        }
    }
}
