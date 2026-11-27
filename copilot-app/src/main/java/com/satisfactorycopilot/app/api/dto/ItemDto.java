package com.satisfactorycopilot.app.api.dto;

import com.satisfactorycopilot.domain.Item;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Item dénormalisé de l'API (D-19, D-23). {@code form} fixe l'unité des débits : pièces/min pour {@code SOLID},
 * m³/min pour {@code LIQUID} et {@code GAS}.
 */
public record ItemDto(@Schema(description = "Identifiant du jeu", example = "Desc_Plastic_C") String id,
                      @Schema(description = "Nom dans la langue configurée", example = "Plastique") String name,
                      @Schema(description = "SOLID : débits en pièces/min ; LIQUID, GAS : en m³/min") Form form) {

    /** Forme physique, recopiée du domaine pour que le contrat HTTP ne bouge pas avec lui. */
    public enum Form {
        SOLID, LIQUID, GAS
    }

    public static ItemDto of(Item item) {
        Form form = switch (item.form()) {
            case SOLID -> Form.SOLID;
            case LIQUID -> Form.LIQUID;
            case GAS -> Form.GAS;
        };
        return new ItemDto(item.id().value(), item.name(), form);
    }
}
