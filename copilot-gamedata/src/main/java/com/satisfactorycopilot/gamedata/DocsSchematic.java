package com.satisfactorycopilot.gamedata;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;

import java.util.List;

/**
 * Schematic (déblocage) tel que décrit par le jeu, forme brute. Tous les champs sont présents sur les 574
 * schematics réels (relevé du 2026-11-21).
 *
 * @param techTier       palier, entier en texte ({@code "0"} à {@code "9"})
 * @param relevantEvents {@code ""} ou liste Unreal d'événements, ex. {@code (EV_Christmas)}
 * @param unlocks        tableau d'objets requis ; une entrée {@code null} est refusée ({@code contentNulls}), sans quoi
 *                       Jackson l'accepterait en silence
 */
@JsonIgnoreProperties(ignoreUnknown = true)
record DocsSchematic(
        @JsonProperty(value = "ClassName", required = true) @JsonSetter(nulls = Nulls.FAIL) String className,
        @JsonProperty(value = "mDisplayName", required = true) @JsonSetter(nulls = Nulls.FAIL) String displayName,
        @JsonProperty(value = "mType", required = true) @JsonSetter(nulls = Nulls.FAIL) String type,
        @JsonProperty(value = "mTechTier", required = true) @JsonSetter(nulls = Nulls.FAIL) String techTier,
        @JsonProperty(value = "mRelevantEvents", required = true) @JsonSetter(nulls = Nulls.FAIL) String relevantEvents,
        @JsonProperty(value = "mUnlocks", required = true) @JsonSetter(nulls = Nulls.FAIL, contentNulls = Nulls.FAIL)
        List<DocsUnlock> unlocks) {

    public DocsSchematic {
        unlocks = List.copyOf(unlocks);
    }
}
