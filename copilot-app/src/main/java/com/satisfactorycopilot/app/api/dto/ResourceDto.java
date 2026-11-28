package com.satisfactorycopilot.app.api.dto;

import com.satisfactorycopilot.application.catalog.CatalogQueries;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Source libre qu'un plafond saisi peut borner (D-74).
 *
 * @param mapMaximumPerMinute débit maximal sur toute la carte, plafond appliqué quand aucun n'est saisi
 */
public record ResourceDto(ItemDto item,
                          @Schema(description = "Débit maximal sur toute la carte, plafond appliqué quand aucun n'est"
                                  + " saisi", example = "92100")
                          double mapMaximumPerMinute) {

    public static ResourceDto of(CatalogQueries.Resource resource) {
        return new ResourceDto(ItemDto.of(resource.item()), resource.mapMaximum().perMinute());
    }
}
