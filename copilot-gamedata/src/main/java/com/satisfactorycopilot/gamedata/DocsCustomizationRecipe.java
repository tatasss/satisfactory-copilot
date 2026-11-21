package com.satisfactorycopilot.gamedata;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;

/**
 * Recette cosmétique ({@code FGCustomizationRecipe} : matériaux, peintures…). Seul son nom est lu : 106 cibles de
 * déblocage réelles en sont, et le monde fermé des cibles doit les connaître (T3).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
record DocsCustomizationRecipe(
        @JsonProperty(value = "ClassName", required = true) @JsonSetter(nulls = Nulls.FAIL) String className) {
}
