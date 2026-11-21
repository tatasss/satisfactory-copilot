package com.satisfactorycopilot.domain;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Stream;

import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.mapping;
import static java.util.stream.Collectors.toUnmodifiableList;

/**
 * Référentiel immuable des données du jeu (items, machines, recettes).
 * <p>
 * Invariant : toute référence d'une recette (items, machine) existe dans le catalogue.
 * Un catalogue incohérent ne peut pas être construit.
 */
public final class GameCatalog {

    private final Map<ItemId, Item> items;
    private final Map<MachineId, Machine> machines;
    private final Map<RecipeId, Recipe> recipes;
    private final Map<ItemId, List<Recipe>> recipesByProduct;

    public GameCatalog(Collection<Item> items, Collection<Machine> machines, Collection<Recipe> recipes) {
        this.items = index(items, Item::id, "item");
        this.machines = index(machines, Machine::id, "machine");
        this.recipes = index(recipes, Recipe::id, "recipe");
        checkReferences();
        this.recipesByProduct = this.recipes.values().stream()
                .flatMap(r -> r.products().stream().map(ItemAmount::item).distinct()
                        .map(item -> Map.entry(item, r)))
                .collect(groupingBy(Map.Entry::getKey,
                        mapping(Map.Entry::getValue, toUnmodifiableList())));
    }

    public Optional<Item> item(ItemId id) {
        return Optional.ofNullable(items.get(id));
    }

    public Optional<Machine> machine(MachineId id) {
        return Optional.ofNullable(machines.get(id));
    }

    public Optional<Recipe> recipe(RecipeId id) {
        return Optional.ofNullable(recipes.get(id));
    }

    public Collection<Item> items() {
        return items.values();
    }

    /**
     * Ressources brutes (extraites de la carte), dans l'ordre du catalogue. Attention : ce ne sont pas toutes des
     * sources libres pour le solveur, l'eau étant produite par une recette d'extraction synthétique (D-09).
     */
    public List<Item> rawResources() {
        return items.values().stream().filter(Item::rawResource).toList();
    }

    public Collection<Machine> machines() {
        return machines.values();
    }

    public Collection<Recipe> recipes() {
        return recipes.values();
    }

    /** Toutes les recettes (standard et alternatives) qui produisent cet item, sous-produits inclus. */
    public List<Recipe> recipesProducing(ItemId item) {
        return recipesByProduct.getOrDefault(item, List.of());
    }

    private void checkReferences() {
        List<String> errors = new ArrayList<>();
        for (Recipe recipe : recipes.values()) {
            if (!machines.containsKey(recipe.machine())) {
                errors.add(recipe.id() + " -> unknown machine " + recipe.machine());
            }
            Stream.concat(recipe.ingredients().stream(), recipe.products().stream())
                    .map(ItemAmount::item)
                    .filter(item -> !items.containsKey(item))
                    .distinct()
                    .forEach(item -> errors.add(recipe.id() + " -> unknown item " + item));
        }
        if (!errors.isEmpty()) {
            throw new IllegalArgumentException("Inconsistent catalog: " + errors);
        }
    }

    private static <K, V> Map<K, V> index(Collection<V> values, Function<V, K> key, String kind) {
        Map<K, V> map = new LinkedHashMap<>();
        for (V value : values) {
            if (map.putIfAbsent(key.apply(value), value) != null) {
                throw new IllegalArgumentException("Duplicate " + kind + " id: " + key.apply(value));
            }
        }
        return Collections.unmodifiableMap(map);
    }
}
