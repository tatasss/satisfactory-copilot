package com.satisfactorycopilot.gamedata;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;

/** Machine de production telle que décrite par le jeu, forme brute ({@code mPowerConsumption} en texte). */
@JsonIgnoreProperties(ignoreUnknown = true)
record DocsMachine(
        @JsonProperty(value = "ClassName", required = true) @JsonSetter(nulls = Nulls.FAIL) String className,
        @JsonProperty(value = "mDisplayName", required = true) @JsonSetter(nulls = Nulls.FAIL) String displayName,
        @JsonProperty(value = "mPowerConsumption", required = true) @JsonSetter(nulls = Nulls.FAIL) String powerConsumption) {
}
