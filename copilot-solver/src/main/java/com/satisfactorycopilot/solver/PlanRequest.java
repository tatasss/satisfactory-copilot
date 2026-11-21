package com.satisfactorycopilot.solver;

import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.domain.Progression;
import com.satisfactorycopilot.domain.Rate;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Demande de plan (S-01) : cibles (unités/min), progression du joueur, plafonds d'extraction explicites, maxima de
 * la carte (poids de rareté et plafond par défaut d'une source libre, D-08b) et surcharges de politique de surplus.
 */
public record PlanRequest(Map<ItemId, Rate> targets, Progression progression, Map<ItemId, Rate> caps,
                          Map<ItemId, Rate> mapMaxima, Map<ItemId, SurplusPolicy> surplus) {

    /**
     * Plus petite cible acceptée, en unités/min : en deçà, elle se perdrait dans la tolérance du vérificateur
     * ({@link PlanVerifier#TOLERANCE}) et un plan vide passerait pour la satisfaire.
     */
    public static final double MIN_TARGET = 1e-6;

    public PlanRequest {
        targets = copy(targets, "targets");
        Objects.requireNonNull(progression, "progression");
        caps = copy(caps, "caps");
        mapMaxima = copy(mapMaxima, "mapMaxima");
        surplus = copy(surplus, "surplus");
        targets.forEach((item, rate) -> require(rate.perMinute() >= MIN_TARGET, "target", item, rate));
        caps.forEach((item, rate) -> require(rate.perMinute() >= 0, "cap", item, rate));
        mapMaxima.forEach((item, rate) -> require(rate.perMinute() > 0, "map maximum", item, rate));
    }

    private static void require(boolean condition, String what, ItemId item, Rate rate) {
        if (!condition) {
            throw new IllegalArgumentException(what + " of " + item + " is out of range: " + rate.perMinute());
        }
    }

    public static PlanRequest of(Map<ItemId, Rate> targets, Progression progression, Map<ItemId, Rate> mapMaxima) {
        return new PlanRequest(targets, progression, Map.of(), mapMaxima, Map.of());
    }

    public PlanRequest withCap(ItemId item, Rate cap) {
        Map<ItemId, Rate> next = new LinkedHashMap<>(caps);
        next.put(item, cap);
        return new PlanRequest(targets, progression, next, mapMaxima, surplus);
    }

    public PlanRequest withSurplus(ItemId item, SurplusPolicy policy) {
        Map<ItemId, SurplusPolicy> next = new LinkedHashMap<>(surplus);
        next.put(item, policy);
        return new PlanRequest(targets, progression, caps, mapMaxima, next);
    }

    /** Copie ordonnée ; une clé ou une valeur nulle serait lue plus loin comme une absence : refusée. */
    private static <V> Map<ItemId, V> copy(Map<ItemId, V> map, String name) {
        Objects.requireNonNull(map, name);
        map.forEach((item, value) -> {
            if (item == null || value == null) {
                throw new IllegalArgumentException(name + " has a null key or value: " + item + " -> " + value);
            }
        });
        return Collections.unmodifiableMap(new LinkedHashMap<>(map));
    }
}
