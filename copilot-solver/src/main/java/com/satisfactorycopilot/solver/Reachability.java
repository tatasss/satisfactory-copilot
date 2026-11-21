package com.satisfactorycopilot.solver;

import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.Item;
import com.satisfactorycopilot.domain.ItemAmount;
import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.domain.Recipe;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Diagnostic préalable au LP (S3-5). Un item est atteignable s'il est une source libre, ou le produit d'une recette
 * disponible dont tous les ingrédients sont atteignables (point fixe). Une cible inatteignable rendrait le LP
 * infaisable sans explication : on nomme plutôt les items sans source dont elle dépend.
 */
final class Reachability {

    private Reachability() {
    }

    static Optional<Infeasible> check(GameCatalog catalog, List<Recipe> recipes, Set<ItemId> free,
                                      Map<ItemId, ?> targets) {
        Set<ItemId> reachable = new HashSet<>(free);
        boolean grew = true;
        while (grew) {
            grew = false;
            for (Recipe recipe : recipes) {
                if (recipe.ingredients().stream().allMatch(in -> reachable.contains(in.item()))) {
                    for (ItemAmount out : recipe.products()) {
                        grew |= reachable.add(out.item());
                    }
                }
            }
        }
        List<ItemId> unreachable = catalog.items().stream().map(Item::id)
                .filter(targets::containsKey).filter(id -> !reachable.contains(id)).toList();
        if (unreachable.isEmpty()) {
            return Optional.empty();
        }

        // Remontée depuis les cibles inatteignables : un item inatteignable sans recette disponible qui le produit
        // est une source manquante ; sinon on remonte vers les ingrédients inatteignables de ses recettes.
        Set<ItemId> missing = new HashSet<>();
        Set<ItemId> visited = new HashSet<>();
        Deque<ItemId> toVisit = new ArrayDeque<>(unreachable);
        while (!toVisit.isEmpty()) {
            ItemId item = toVisit.pop();
            if (!visited.add(item)) {
                continue;
            }
            List<Recipe> producers = recipes.stream().filter(r -> r.produces(item)).toList();
            if (producers.isEmpty()) {
                missing.add(item);
            }
            producers.forEach(r -> r.ingredients().stream().map(ItemAmount::item)
                    .filter(in -> !reachable.contains(in)).forEach(toVisit::add));
        }
        List<ItemId> missingSources = catalog.items().stream().map(Item::id).filter(missing::contains).toList();
        return Optional.of(new Infeasible(Infeasible.Reason.UNREACHABLE, unreachable, missingSources,
                message(catalog, unreachable, missingSources)));
    }

    /**
     * Distingue, parmi les items sans source, ceux qu'une recette du catalogue produit mais que la progression ne
     * débloque pas (cas le plus courant : il suffit d'avancer), et signale un cycle de recettes sans entrée.
     */
    private static String message(GameCatalog catalog, List<ItemId> unreachable, List<ItemId> missingSources) {
        if (missingSources.isEmpty()) {
            return "unreachable targets " + unreachable + ": their recipes form a cycle with no entry (no free source"
                    + " nor available recipe feeds it)";
        }
        List<ItemId> locked = missingSources.stream().filter(id -> !catalog.recipesProducing(id).isEmpty()).toList();
        List<ItemId> sourceless = missingSources.stream().filter(id -> !locked.contains(id)).toList();
        StringBuilder message = new StringBuilder("unreachable targets " + unreachable + ":");
        if (!locked.isEmpty()) {
            message.append(" produced only by recipes not unlocked by the progression ").append(locked).append(';');
        }
        if (!sourceless.isEmpty()) {
            message.append(" no free source nor recipe at all ").append(sourceless).append(';');
        }
        return message.substring(0, message.length() - 1);
    }
}
