package com.satisfactorycopilot.solver;

import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.Item;
import com.satisfactorycopilot.domain.ItemAmount;
import com.satisfactorycopilot.domain.ItemForm;
import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.domain.Machine;
import com.satisfactorycopilot.domain.MachineId;
import com.satisfactorycopilot.domain.PowerRange;
import com.satisfactorycopilot.domain.Recipe;
import com.satisfactorycopilot.domain.RecipeId;
import com.satisfactorycopilot.domain.Schematic;
import com.satisfactorycopilot.domain.SchematicId;
import com.satisfactorycopilot.domain.SchematicType;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Catalogue de test du solveur. Chaque recette est débloquée par le schematic de son palier : palier 0 = schematic
 * de démarrage (toujours disponible), palier n ≥ 1 = milestone {@code Schematic_Tn_C}.
 */
final class Fixture {

    static final MachineId MACHINE = MachineId.of("Build_M_C");
    static final double MACHINE_MW = 4;

    private final List<Item> items = new ArrayList<>();
    private final List<RecipeSpec> recipes = new ArrayList<>();
    private boolean syntheticWater;
    private final Map<String, PowerRange> powers = new LinkedHashMap<>();

    /** Puissance [P, P] d'une recette, au lieu des {@link #MACHINE_MW} par défaut. */
    Fixture power(String recipeId, double mw) {
        powers.put(recipeId, new PowerRange(mw, mw));
        return this;
    }

    /** Eau (ressource brute fluide) et sa recette synthétique d'extraction, 120 m³/min à 20 MW (D-09), au palier 0. */
    /** Machine à puissance variable : [min, max] MW à 100 % (D-10). */
    Fixture powerRange(String recipeId, double minMW, double maxMW) {
        powers.put(recipeId, new PowerRange(minMW, maxMW));
        return this;
    }

    Fixture syntheticWater() {
        items.add(new Item(id("Water"), "Water", ItemForm.LIQUID, 0, true, false));
        syntheticWater = true;
        return this;
    }

    private record RecipeSpec(String id, double cycleSeconds, List<ItemAmount> in, List<ItemAmount> out, int tier) {
    }

    static ItemId id(String name) {
        return ItemId.of("Desc_" + name + "_C");
    }

    /** Ressource brute solide, sinkable. */
    Fixture raw(String name) {
        items.add(new Item(id(name), name, ItemForm.SOLID, 1, true, true));
        return this;
    }

    /** Ressource brute fluide (pétrole), non sinkable. */
    Fixture rawFluid(String name) {
        items.add(new Item(id(name), name, ItemForm.LIQUID, 0, true, false));
        return this;
    }

    Fixture solid(String name, int sinkPoints) {
        items.add(new Item(id(name), name, ItemForm.SOLID, sinkPoints, false, sinkPoints > 0));
        return this;
    }

    Fixture fluid(String name) {
        items.add(new Item(id(name), name, ItemForm.LIQUID, 0, false, false));
        return this;
    }

    /** Recette au palier 0 ; {@code in} et {@code out} alternent nom et quantité par cycle. */
    Fixture recipe(String id, double cycleSeconds, Object[] in, Object[] out) {
        return recipe(id, cycleSeconds, in, out, 0);
    }

    Fixture recipe(String id, double cycleSeconds, Object[] in, Object[] out, int tier) {
        recipes.add(new RecipeSpec(id, cycleSeconds, amounts(in), amounts(out), tier));
        return this;
    }

    static Object[] of(Object... nameAndQuantity) {
        return nameAndQuantity;
    }

    private static List<ItemAmount> amounts(Object[] spec) {
        List<ItemAmount> amounts = new ArrayList<>();
        for (int i = 0; i < spec.length; i += 2) {
            amounts.add(new ItemAmount(id((String) spec[i]), ((Number) spec[i + 1]).doubleValue()));
        }
        return amounts;
    }

    private PowerRange power(String recipeId) {
        return powers.getOrDefault(recipeId, new PowerRange(MACHINE_MW, MACHINE_MW));
    }

    static SchematicId tierSchematic(int tier) {
        return SchematicId.of(tier == 0 ? "Schematic_Start_C" : "Schematic_T" + tier + "_C");
    }

    GameCatalog build() {
        Map<Integer, Set<RecipeId>> byTier = new LinkedHashMap<>();
        byTier.put(0, new java.util.LinkedHashSet<>());
        List<Recipe> built = new ArrayList<>();
        for (RecipeSpec spec : recipes) {
            RecipeId id = RecipeId.of(spec.id());
            byTier.computeIfAbsent(spec.tier(), t -> new java.util.LinkedHashSet<>()).add(id);
            built.add(new Recipe(id, spec.id(), MACHINE, spec.cycleSeconds(), spec.in(), spec.out(), false,
                    Set.of(tierSchematic(spec.tier())), power(spec.id()), false));
        }
        if (syntheticWater) {
            RecipeId water = RecipeId.of("Synthetic_WaterExtraction_C");
            byTier.get(0).add(water);
            built.add(new Recipe(water, "Water", MACHINE, 1, List.of(), List.of(new ItemAmount(id("Water"), 2)), false,
                    Set.of(tierSchematic(0)), new PowerRange(20, 20), true));
        }
        List<Schematic> schematics = byTier.entrySet().stream()
                .map(e -> new Schematic(tierSchematic(e.getKey()), "T" + e.getKey(),
                        e.getKey() == 0 ? SchematicType.CUSTOM : SchematicType.MILESTONE, e.getKey(),
                        e.getValue(), Set.of(), false, e.getKey() == 0))
                .collect(Collectors.toList());
        return new GameCatalog(items, List.of(new Machine(MACHINE, "M", MACHINE_MW)), built, schematics);
    }
}
