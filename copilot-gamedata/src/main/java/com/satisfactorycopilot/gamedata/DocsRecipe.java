package com.satisfactorycopilot.gamedata;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;

/**
 * Recette automatisée telle que décrite par le jeu, forme brute (listes Unreal non parsées).
 * Seules les recettes produites dans une machine sont décodées ainsi : une recette manuelle est écartée
 * sur la seule lecture de {@link Header} (B-16, et caractérisation de l'étape 2).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
record DocsRecipe(
        @JsonProperty(value = "ClassName", required = true) @JsonSetter(nulls = Nulls.FAIL) String className,
        @JsonProperty(value = "mDisplayName", required = true) @JsonSetter(nulls = Nulls.FAIL) String displayName,
        @JsonProperty(value = "mIngredients", required = true) @JsonSetter(nulls = Nulls.FAIL) String ingredients,
        @JsonProperty(value = "mProduct", required = true) @JsonSetter(nulls = Nulls.FAIL) String product,
        @JsonProperty(value = "mProducedIn", required = true) @JsonSetter(nulls = Nulls.FAIL) String producedIn,
        // sic : la faute de frappe vient du jeu
        @JsonProperty(value = "mManufactoringDuration", required = true) @JsonSetter(nulls = Nulls.FAIL) String manufacturingDuration,
        // Exigés par le décodeur pour une recette d'une machine variable seulement (E-16) ; ignorés sinon (E-15).
        @JsonProperty("mVariablePowerConsumptionConstant") String variablePowerConstant,
        @JsonProperty("mVariablePowerConsumptionFactor") String variablePowerFactor) {

    /** Ce qui suffit à décider si la recette est automatisée. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Header(
            @JsonProperty(value = "ClassName", required = true) @JsonSetter(nulls = Nulls.FAIL) String className,
            @JsonProperty(value = "mProducedIn", required = true) @JsonSetter(nulls = Nulls.FAIL) String producedIn,
            // Lu pour les recettes manuelles : trouver la recette de construction de l'extracteur d'eau (E-18).
            @JsonProperty("mProduct") String product) {
    }
}
