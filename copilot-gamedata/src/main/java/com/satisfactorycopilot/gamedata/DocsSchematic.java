package com.satisfactorycopilot.gamedata;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;

import java.util.List;

/**
 * Schematic (déblocage) tel que décrit par le jeu, forme brute.
 *
 * @param unlocks tableau d'objets requis ; une entrée {@code null} est refusée ({@code contentNulls}), sans quoi
 *                Jackson l'accepterait en silence
 */
@JsonIgnoreProperties(ignoreUnknown = true)
record DocsSchematic(
        @JsonProperty(value = "mType", required = true) @JsonSetter(nulls = Nulls.FAIL) String type,
        @JsonProperty(value = "mUnlocks", required = true) @JsonSetter(nulls = Nulls.FAIL, contentNulls = Nulls.FAIL)
        List<DocsUnlock> unlocks) {

    public DocsSchematic {
        unlocks = List.copyOf(unlocks);
    }
}
