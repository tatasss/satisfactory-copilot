package com.satisfactorycopilot.domain;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Recette de production automatisée, à 100 % d'horloge.
 * <p>
 * Les items et la machine sont référencés par identifiant : la résolution se fait via
 * {@link GameCatalog}, qui garantit l'intégrité référentielle.
 * <p>
 * Le calcul du débit de base vit ici car c'est une propriété intrinsèque de la recette.
 * Tout ce qui relève de l'optimisation (nombre de machines, overclock, choix de recettes)
 * appartient au solveur.
 *
 * @param alternate  débloquée par un schematic {@link SchematicType#ALTERNATE} (disque dur)
 * @param unlockedBy schematics qui débloquent la recette (provenance, S2-3). Ordre d'itération non déterministe
 *                   (Set.copyOf) : pour construire un LP, filtrer {@code catalog.schematics()}, jamais itérer cet ensemble (R-03)
 * @param power      consommation électrique d'une machine à 100 % d'horloge (D-10)
 * @param synthetic  générée par l'adaptateur, absente des fichiers du jeu (extraction d'eau, E-20)
 */
public record Recipe(
        RecipeId id,
        String name,
        MachineId machine,
        double cycleSeconds,
        List<ItemAmount> ingredients,
        List<ItemAmount> products,
        boolean alternate,
        Set<SchematicId> unlockedBy,
        PowerRange power,
        boolean synthetic) {

    public Recipe {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(machine, "machine");
        if (!Double.isFinite(cycleSeconds) || cycleSeconds <= 0) {
            throw new IllegalArgumentException("cycleSeconds must be finite and > 0, got " + cycleSeconds);
        }
        ingredients = List.copyOf(Objects.requireNonNull(ingredients, "ingredients"));
        products = List.copyOf(Objects.requireNonNull(products, "products"));
        unlockedBy = Set.copyOf(Objects.requireNonNull(unlockedBy, "unlockedBy"));
        Objects.requireNonNull(power, "power");
        if (synthetic && alternate) {
            throw new IllegalArgumentException("recipe " + id + " cannot be both synthetic and alternate");
        }
        if (products.isEmpty()) {
            throw new IllegalArgumentException("recipe " + id + " must produce at least one item");
        }
    }

    /** Débits des produits pour une machine à 100 %. */
    public List<ItemRate> productRates() {
        return toRates(products);
    }

    /** Débits des ingrédients pour une machine à 100 %. */
    public List<ItemRate> ingredientRates() {
        return toRates(ingredients);
    }

    public boolean produces(ItemId item) {
        return products.stream().anyMatch(p -> p.item().equals(item));
    }

    public boolean consumes(ItemId item) {
        return ingredients.stream().anyMatch(i -> i.item().equals(item));
    }

    public Optional<Rate> productRateOf(ItemId item) {
        return rateOf(products, item);
    }

    public Optional<Rate> ingredientRateOf(ItemId item) {
        return rateOf(ingredients, item);
    }

    private List<ItemRate> toRates(List<ItemAmount> amounts) {
        return amounts.stream()
                .map(a -> new ItemRate(a.item(), Rate.fromCycle(a.quantity(), cycleSeconds)))
                .toList();
    }

    private Optional<Rate> rateOf(List<ItemAmount> amounts, ItemId item) {
        return amounts.stream()
                .filter(a -> a.item().equals(item))
                .map(a -> Rate.fromCycle(a.quantity(), cycleSeconds))
                .reduce(Rate::plus);
    }
}
