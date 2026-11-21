package com.satisfactorycopilot.gamedata;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;

/**
 * Entrée de {@code mUnlocks}, forme brute.
 *
 * @param unlockClass classe de déblocage ({@code BP_UnlockRecipe_C}…) : présente sur les 672 entrées réelles
 * @param recipes     optionnel : seules les classes qui débloquent des recettes le portent (400 entrées réelles).
 *                    Un {@code null} JSON explicite est rejeté par {@link DocsDecoder} avant le binding.
 * @param schematics  optionnel : schematics accordés, portés par {@code BP_UnlockSchematic_C} (T3b)
 */
@JsonIgnoreProperties(ignoreUnknown = true)
record DocsUnlock(
        @JsonProperty(value = "Class", required = true) @JsonSetter(nulls = Nulls.FAIL) String unlockClass,
        @JsonProperty("mRecipes") String recipes,
        @JsonProperty("mSchematics") String schematics) {
}
