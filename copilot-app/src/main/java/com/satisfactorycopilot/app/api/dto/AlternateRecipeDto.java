package com.satisfactorycopilot.app.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * Recette alternative proposée au choix (D-23).
 *
 * @param outputs produits d'<em>une</em> machine à 100 %, dans l'ordre du jeu ; {@code outputs[0]} est le produit
 *                principal (D-20)
 */
public record AlternateRecipeDto(String id, String name, MachineRefDto machine,
                                 @Schema(description = "Produits d'une machine à 100 %, dans l'ordre du jeu ;"
                                         + " outputs[0] est le produit principal")
                                 List<ItemRateDto> outputs) {
}
