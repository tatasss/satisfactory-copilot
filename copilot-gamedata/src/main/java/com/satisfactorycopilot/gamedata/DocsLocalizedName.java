package com.satisfactorycopilot.gamedata;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;

/**
 * Nom affiché d'une classe dans un fichier localisé (ex. fr.json).
 *
 * @param className   brut ({@code JsonNode}) : il n'est lu, et son type contrôlé, que si un nom non vide est
 *                    fourni, comme avant le passage aux records (E-02). Absent : {@code null}.
 * @param displayName optionnel ; un {@code null} JSON explicite est rejeté par {@link DocsDecoder}
 */
@JsonIgnoreProperties(ignoreUnknown = true)
record DocsLocalizedName(@JsonProperty("ClassName") JsonNode className, @JsonProperty("mDisplayName") String displayName) {
}
