package com.satisfactorycopilot.gamedata;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;

/**
 * Item tel que décrit par le jeu (classe portant un {@code mForm} autre que {@code RF_INVALID}), forme brute.
 *
 * @param sinkPoints optionnel : absent ({@code null}) sur 4 items réels. Un {@code null} JSON explicite est
 *                   rejeté par {@link DocsDecoder} avant le binding.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
record DocsItem(
        @JsonProperty(value = "ClassName", required = true) @JsonSetter(nulls = Nulls.FAIL) String className,
        @JsonProperty(value = "mDisplayName", required = true) @JsonSetter(nulls = Nulls.FAIL) String displayName,
        @JsonProperty(value = "mForm", required = true) @JsonSetter(nulls = Nulls.FAIL) String form,
        @JsonProperty("mResourceSinkPoints") String sinkPoints) {
}
