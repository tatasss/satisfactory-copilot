package com.satisfactorycopilot.solver;

import java.util.Collection;
import com.satisfactorycopilot.domain.RecipeId;
import com.satisfactorycopilot.domain.Recipe;
import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.domain.Progression;
import com.satisfactorycopilot.domain.Rate;

import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Demande de plan (S-01) : cibles (unités/min), progression du joueur, plafonds d'extraction explicites, maxima de
 * la carte (poids de rareté et plafond par défaut d'une source libre, D-08b), surcharges de politique de surplus,
 * critères lexicographiques ordonnés (L-01), tolérance relative de leur figement (L-02, S3-6) et mode (D-14) : en mode
 * {@link PlanMode#MAXIMISE}, les cibles sont des proportions ; {@code powerBasis} dit ce que mesure le critère
 * {@link Criterion#POWER} (W-01). {@code excludedRecipes} retire des recettes que la progression débloque : un
 * schematic en débloque parfois plus que l'appelant ne veut en autoriser (API REST, D-17).
 */
public record PlanRequest(Map<ItemId, Rate> targets, Progression progression, Map<ItemId, Rate> caps,
                          Map<ItemId, Rate> mapMaxima, Map<ItemId, SurplusPolicy> surplus,
                          List<Criterion> criteria, double freezeTolerance, PlanMode mode, PowerBasis powerBasis,
                          Set<RecipeId> excludedRecipes) {

    /**
     * Plus petite cible acceptée, en unités/min : en deçà, elle se perdrait dans la tolérance du vérificateur
     * ({@link PlanVerifier#TOLERANCE}) et un plan vide passerait pour la satisfaire.
     */
    public static final double MIN_TARGET = 1e-6;

    /** ε par défaut (S3-6) : au-dessus de la tolérance du solveur, assez fin pour ne rien sacrifier de visible. */
    public static final double DEFAULT_FREEZE_TOLERANCE = 1e-6;

    /** En deçà, le figement passe sous la tolérance du solveur et du vérificateur (revue de T2). */
    public static final double MIN_FREEZE_TOLERANCE = 1e-6;

    /** Au-delà, « figer » un niveau n'aurait plus de sens. */
    public static final double MAX_FREEZE_TOLERANCE = 0.5;

    public PlanRequest {
        targets = copy(targets, "targets");
        Objects.requireNonNull(progression, "progression");
        caps = copy(caps, "caps");
        mapMaxima = copy(mapMaxima, "mapMaxima");
        surplus = copy(surplus, "surplus");
        criteria = List.copyOf(Objects.requireNonNull(criteria, "criteria"));
        Objects.requireNonNull(mode, "mode");
        Objects.requireNonNull(powerBasis, "powerBasis");
        excludedRecipes = Set.copyOf(Objects.requireNonNull(excludedRecipes, "excludedRecipes"));
        targets.forEach((item, rate) -> require(rate.perMinute() >= MIN_TARGET, "target", item, rate));
        caps.forEach((item, rate) -> require(rate.perMinute() >= 0, "cap", item, rate));
        mapMaxima.forEach((item, rate) -> require(rate.perMinute() > 0, "map maximum", item, rate));
        if (criteria.isEmpty()) {
            throw new IllegalArgumentException("at least one criterion is required");
        }
        Set<Criterion> seen = new HashSet<>();
        for (Criterion c : criteria) {
            if (!seen.add(c)) {
                throw new IllegalArgumentException("criterion " + c + " is listed twice in " + criteria);
            }
        }
        if (!(freezeTolerance >= MIN_FREEZE_TOLERANCE && freezeTolerance <= MAX_FREEZE_TOLERANCE)) {
            throw new IllegalArgumentException("freeze tolerance must be in [" + MIN_FREEZE_TOLERANCE + ", "
                    + MAX_FREEZE_TOLERANCE + "], got " + freezeTolerance);
        }
    }

    private static void require(boolean condition, String what, ItemId item, Rate rate) {
        if (!condition) {
            throw new IllegalArgumentException(what + " of " + item + " is out of range: " + rate.perMinute());
        }
    }

    public static PlanRequest of(Map<ItemId, Rate> targets, Progression progression, Map<ItemId, Rate> mapMaxima) {
        return new PlanRequest(targets, progression, Map.of(), mapMaxima, Map.of(),
                List.of(Criterion.WEIGHTED_RESOURCES), DEFAULT_FREEZE_TOLERANCE, PlanMode.FIXED,
                PowerBasis.AVERAGE, Set.of());
    }

    public PlanRequest withCap(ItemId item, Rate cap) {
        Map<ItemId, Rate> next = new LinkedHashMap<>(caps);
        next.put(item, cap);
        return new PlanRequest(targets, progression, next, mapMaxima, surplus, criteria, freezeTolerance, mode,
                powerBasis, excludedRecipes);
    }

    public PlanRequest withSurplus(ItemId item, SurplusPolicy policy) {
        Map<ItemId, SurplusPolicy> next = new LinkedHashMap<>(surplus);
        next.put(item, policy);
        return new PlanRequest(targets, progression, caps, mapMaxima, next, criteria, freezeTolerance, mode,
                powerBasis, excludedRecipes);
    }

    /** Critères dans l'ordre lexicographique : le premier est optimisé d'abord, puis figé (D-03). */
    public PlanRequest withCriteria(Criterion... ordered) {
        return new PlanRequest(targets, progression, caps, mapMaxima, surplus, List.of(ordered), freezeTolerance,
                mode, powerBasis, excludedRecipes);
    }

    public PlanRequest withFreezeTolerance(double epsilon) {
        return new PlanRequest(targets, progression, caps, mapMaxima, surplus, criteria, epsilon, mode,
                powerBasis, excludedRecipes);
    }

    public PlanRequest withPowerBasis(PowerBasis next) {
        return new PlanRequest(targets, progression, caps, mapMaxima, surplus, criteria, freezeTolerance, mode,
                next, excludedRecipes);
    }

    public PlanRequest withMode(PlanMode next) {
        return new PlanRequest(targets, progression, caps, mapMaxima, surplus, criteria, freezeTolerance, next,
                powerBasis, excludedRecipes);
    }

    /**
     * Même demande sans ces recettes, en plus de celles déjà exclues : un schematic débloque parfois plus que ce que
     * l'appelant veut autoriser (alternatives choisies une à une par l'API, D-17).
     */
    public PlanRequest withoutRecipes(Collection<RecipeId> recipes) {
        Set<RecipeId> next = new HashSet<>(excludedRecipes);
        next.addAll(recipes);
        return new PlanRequest(targets, progression, caps, mapMaxima, surplus, criteria, freezeTolerance, mode,
                powerBasis, next);
    }

    /** Recettes que le solveur peut utiliser : celles de la progression, moins les exclues, dans l'ordre du catalogue. */
    public List<Recipe> availableRecipes(GameCatalog catalog) {
        return catalog.availableRecipes(progression).stream().filter(r -> !excludedRecipes.contains(r.id())).toList();
    }

    /** Même demande en mode fixe, cibles multipliées par λ : la demande du plan à λ (D-13, D-14). */
    PlanRequest scaled(double lambda) {
        Map<ItemId, Rate> next = new LinkedHashMap<>();
        targets.forEach((item, rate) -> next.put(item, Rate.perMinute(rate.perMinute() * lambda)));
        return new PlanRequest(next, progression, caps, mapMaxima, surplus, criteria, freezeTolerance, PlanMode.FIXED,
                powerBasis, excludedRecipes);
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
