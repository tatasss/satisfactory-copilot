package com.satisfactorycopilot.gamedata;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;

/**
 * Générateur ({@code FGBuildableGeneratorFuel}, {@code FGBuildableGeneratorNuclear},
 * {@code FGBuildableGeneratorGeoThermal}), forme brute. Seuls l'identité et le nom sont lus : un générateur produit
 * de l'électricité, sa puissance consommée est nulle et sa production vient du relevé de l'usine.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
record DocsGenerator(
        @JsonProperty(value = "ClassName", required = true) @JsonSetter(nulls = Nulls.FAIL) String className,
        @JsonProperty(value = "mDisplayName", required = true) @JsonSetter(nulls = Nulls.FAIL) String displayName) {
}
