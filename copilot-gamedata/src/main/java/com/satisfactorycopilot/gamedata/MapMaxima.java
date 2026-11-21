package com.satisfactorycopilot.gamedata;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.domain.Rate;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Table versionnée des maxima de la carte (D-08b) : extraction maximale théorique de chaque source libre, en
 * unités par minute (m³/min pour les fluides). Les Docs.json n'ont aucune donnée de carte ; les valeurs, leurs
 * hypothèses et leurs sources sont dans {@code map-maxima.json}. Elles servent de plafond par défaut et de poids
 * de rareté (poids = 1 / maximum) au solveur.
 */
public final class MapMaxima {

    static final String RESOURCE = "/map-maxima.json";

    private MapMaxima() {
    }

    /** Lit la table embarquée. */
    public static Map<ItemId, Rate> load() {
        try (InputStream in = MapMaxima.class.getResourceAsStream(RESOURCE)) {
            if (in == null) {
                throw new GameDataFormatException("Missing resource " + RESOURCE);
            }
            return load(in);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Lit une table au format de {@code map-maxima.json}, dans l'ordre du fichier. */
    public static Map<ItemId, Rate> load(InputStream in) {
        JsonNode root;
        try {
            // Un id en double serait écrasé par le dernier, et un objet en trop après la table ignoré : refusés.
            root = new ObjectMapper().enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                    .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).readTree(in);
        } catch (JsonProcessingException e) {
            throw new GameDataFormatException(RESOURCE + ": malformed JSON: " + e.getOriginalMessage(), e);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        JsonNode table = root == null ? null : root.get("maxima");
        if (table == null || !table.isObject() || table.isEmpty()) {
            throw new GameDataFormatException(RESOURCE + ": \"maxima\" must be a non-empty object");
        }
        Map<ItemId, Rate> maxima = new LinkedHashMap<>();
        table.properties().forEach(e -> {
            if (e.getKey().isBlank()) {
                throw new GameDataFormatException(RESOURCE + ": blank item id in \"maxima\"");
            }
            JsonNode value = e.getValue();
            if (!value.isNumber() || !(value.doubleValue() > 0) || !Double.isFinite(value.doubleValue())) {
                throw new GameDataFormatException(RESOURCE + ": maxima." + e.getKey()
                        + " must be a positive number, got " + value);
            }
            maxima.put(ItemId.of(e.getKey()), Rate.perMinute(value.doubleValue()));
        });
        return Collections.unmodifiableMap(maxima);
    }
}
