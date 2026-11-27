package com.satisfactorycopilot.gamedata;

import tools.jackson.core.JacksonException;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.core.exc.JacksonIOException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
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
            root = JsonMapper.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
                    .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build().readTree(in);
        } catch (JacksonIOException e) {
            // Jackson 3 enveloppe les erreurs d'entrée-sortie dans une exception non vérifiée : ce n'est pas un format.
            throw new UncheckedIOException(e.getCause());
        } catch (JacksonException e) {
            throw new GameDataFormatException(RESOURCE + ": malformed JSON: " + e.getOriginalMessage(), e);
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
            // numberValue().doubleValue() rend l'infini hors des doubles ; JsonNode.doubleValue() lève en Jackson 3.
            double maximum = value.isNumber() ? value.numberValue().doubleValue() : Double.NaN;
            if (!(maximum > 0) || !Double.isFinite(maximum)) {
                throw new GameDataFormatException(RESOURCE + ": maxima." + e.getKey()
                        + " must be a positive number, got " + value);
            }
            maxima.put(ItemId.of(e.getKey()), Rate.perMinute(maximum));
        });
        return Collections.unmodifiableMap(maxima);
    }
}
