package com.satisfactorycopilot.domain;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.mapping;
import static java.util.stream.Collectors.toUnmodifiableList;

/**
 * Référentiel immuable des données du jeu : items, machines, recettes et schematics.
 * <p>
 * Invariants vérifiés à la construction ; un catalogue incohérent ne peut pas être construit :
 * <ul>
 *   <li>toute référence d'une recette (items, machine) existe ;</li>
 *   <li>la provenance est cohérente dans les deux sens : un schematic liste une recette si et seulement si la recette
 *       le cite dans {@code unlockedBy}, et tout schematic accordé existe ;</li>
 *   <li>une recette est alternative si et seulement si un schematic {@link SchematicType#ALTERNATE} la débloque.</li>
 * </ul>
 * Les collections exposées ({@link #recipes()}, {@link #schematics()}…) suivent l'ordre du catalogue, déterministe ;
 * les ensembles portés par les records ({@code Recipe.unlockedBy}, {@code Schematic.unlockedRecipes}…) ne le sont pas
 * (R-03).
 */
public final class GameCatalog {

    private final Map<ItemId, Item> items;
    private final Map<MachineId, Machine> machines;
    private final Map<RecipeId, Recipe> recipes;
    private final Map<SchematicId, Schematic> schematics;
    private final Map<ItemId, List<Recipe>> recipesByProduct;

    public GameCatalog(Collection<Item> items, Collection<Machine> machines, Collection<Recipe> recipes,
                       Collection<Schematic> schematics) {
        this.items = index(items, Item::id, "item");
        this.machines = index(machines, Machine::id, "machine");
        this.recipes = index(recipes, Recipe::id, "recipe");
        this.schematics = index(schematics, Schematic::id, "schematic");
        checkReferences();
        checkProvenance();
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

    public Optional<Schematic> schematic(SchematicId id) {
        return Optional.ofNullable(schematics.get(id));
    }

    /** Tous les schematics, dans l'ordre du catalogue (base de la progression, D-05). */
    public Collection<Schematic> schematics() {
        return schematics.values();
    }

    /**
     * Sources libres du solveur (D-09) : ressources brutes qu'aucune recette synthétique ne produit. L'eau en est
     * exclue, car l'extracteur d'eau est modélisé par une recette (avec ses MW et ses machines).
     */
    public List<Item> freeSources() {
        Set<ItemId> synthesized = recipes.values().stream().filter(Recipe::synthetic)
                .flatMap(r -> r.products().stream().map(ItemAmount::item))
                .collect(Collectors.toSet());
        return rawResources().stream().filter(item -> !synthesized.contains(item.id())).toList();
    }

    /** Schematics de démarrage ({@link Schematic#starting()}), acquis sans rien débloquer, dans l'ordre du catalogue. */
    public List<Schematic> startingSchematics() {
        return schematics.values().stream().filter(Schematic::starting).toList();
    }

    /**
     * Schematics débloqués par la progression, augmentés des schematics de démarrage et fermés sur les accords ({@link Schematic#grantedSchematics()}),
     * dans l'ordre du catalogue. Le parcours garde un ensemble de visités : les accords peuvent former un cycle.
     */
    public List<Schematic> closure(Progression progression) {
        List<SchematicId> unknown = progression.unlocked().stream().filter(id -> !schematics.containsKey(id))
                .sorted(java.util.Comparator.comparing(SchematicId::value)).toList();
        if (!unknown.isEmpty()) {
            throw new IllegalArgumentException("Unknown schematics in progression: " + unknown);
        }
        Set<SchematicId> visited = new HashSet<>();
        Deque<SchematicId> toVisit = new ArrayDeque<>(progression.unlocked());
        startingSchematics().forEach(s -> toVisit.add(s.id()));
        while (!toVisit.isEmpty()) {
            SchematicId id = toVisit.pop();
            if (visited.add(id)) {
                toVisit.addAll(schematics.get(id).grantedSchematics());
            }
        }
        return schematics.values().stream().filter(s -> visited.contains(s.id())).toList();
    }

    /**
     * Recettes disponibles pour la progression : celles qu'au moins un schematic de la fermeture débloque, dans
     * l'ordre du catalogue. La recette synthétique de l'eau suit la même règle (provenance de l'extracteur).
     */
    public List<Recipe> availableRecipes(Progression progression) {
        Set<SchematicId> closure = closure(progression).stream().map(Schematic::id).collect(Collectors.toSet());
        return recipes.values().stream()
                .filter(r -> r.unlockedBy().stream().anyMatch(closure::contains))
                .toList();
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

    /**
     * Provenance cohérente dans les deux sens (S2-3) : un schematic liste une recette si et seulement si la recette
     * le cite dans {@code unlockedBy}, et une recette est alternative si et seulement si un de ces schematics est
     * de type {@link SchematicType#ALTERNATE}.
     */
    private void checkProvenance() {
        List<String> errors = new ArrayList<>();
        for (Recipe recipe : recipes.values()) {
            for (SchematicId id : recipe.unlockedBy()) {
                Schematic schematic = schematics.get(id);
                if (schematic == null) {
                    errors.add(recipe.id() + " -> unknown schematic " + id);
                } else if (!schematic.unlockedRecipes().contains(recipe.id())) {
                    errors.add(recipe.id() + " -> " + id + " does not unlock it");
                }
            }
            boolean byHardDrive = recipe.unlockedBy().stream().map(schematics::get)
                    .anyMatch(s -> s != null && s.type() == SchematicType.ALTERNATE);
            if (recipe.alternate() != byHardDrive) {
                errors.add(recipe.id() + " -> alternate=" + recipe.alternate()
                        + " but unlocked by an ALTERNATE schematic: " + byHardDrive);
            }
        }
        for (Schematic schematic : schematics.values()) {
            schematic.grantedSchematics().stream().filter(id -> !schematics.containsKey(id))
                    .forEach(id -> errors.add(schematic.id() + " -> grants unknown schematic " + id));
            for (RecipeId id : schematic.unlockedRecipes()) {
                Recipe recipe = recipes.get(id);
                if (recipe == null) {
                    errors.add(schematic.id() + " -> unknown recipe " + id);
                } else if (!recipe.unlockedBy().contains(schematic.id())) {
                    errors.add(schematic.id() + " -> " + id + " does not list it in unlockedBy");
                }
            }
        }
        if (!errors.isEmpty()) {
            throw new IllegalArgumentException("Inconsistent provenance: " + errors);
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
