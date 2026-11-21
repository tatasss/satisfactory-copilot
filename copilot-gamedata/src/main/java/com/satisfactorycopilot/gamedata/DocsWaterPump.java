package com.satisfactorycopilot.gamedata;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;

/**
 * Extracteur d'eau ({@code FGBuildableWaterPump}), forme brute. Relevé réel : 20 MW, 2000 L par cycle de 1 s, et
 * {@code Desc_Water_C} pour seule ressource admise. Il devient une machine fixe et une recette synthétique (T5).
 *
 * @param itemsPerCycle    quantité par cycle, en litres pour l'eau (fluide)
 * @param allowedResources liste Unreal des ressources extractibles
 */
@JsonIgnoreProperties(ignoreUnknown = true)
record DocsWaterPump(
        @JsonProperty(value = "ClassName", required = true) @JsonSetter(nulls = Nulls.FAIL) String className,
        @JsonProperty(value = "mDisplayName", required = true) @JsonSetter(nulls = Nulls.FAIL) String displayName,
        @JsonProperty(value = "mPowerConsumption", required = true) @JsonSetter(nulls = Nulls.FAIL) String powerConsumption,
        @JsonProperty(value = "mExtractCycleTime", required = true) @JsonSetter(nulls = Nulls.FAIL) String extractCycleTime,
        @JsonProperty(value = "mItemsPerCycle", required = true) @JsonSetter(nulls = Nulls.FAIL) String itemsPerCycle,
        @JsonProperty(value = "mAllowedResources", required = true) @JsonSetter(nulls = Nulls.FAIL) String allowedResources,
        // Sans cette restriction, la liste ci-dessus ne contraint rien : l'extracteur extrairait tout (E-19).
        @JsonProperty(value = "mOnlyAllowCertainResources", required = true) @JsonSetter(nulls = Nulls.FAIL) String onlyAllowCertainResources) {
}
