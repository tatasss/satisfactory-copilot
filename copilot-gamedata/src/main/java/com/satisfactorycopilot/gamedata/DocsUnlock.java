package com.satisfactorycopilot.gamedata;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Entrée de {@code mUnlocks}, forme brute.
 *
 * @param recipes optionnel : seules 400 des 672 entrées réelles portent {@code mRecipes} (selon la classe de
 *                déblocage). Un {@code null} JSON explicite est rejeté par {@link DocsDecoder} avant le binding.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
record DocsUnlock(@JsonProperty("mRecipes") String recipes) {
}
