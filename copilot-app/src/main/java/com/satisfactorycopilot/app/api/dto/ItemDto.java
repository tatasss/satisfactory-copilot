package com.satisfactorycopilot.app.api.dto;

import com.satisfactorycopilot.domain.Item;

/**
 * Item dénormalisé de l'API (D-19, D-23). {@code form} fixe l'unité des débits : pièces/min pour {@code SOLID},
 * m³/min pour {@code LIQUID} et {@code GAS}.
 */
public record ItemDto(String id, String name, Form form) {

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
