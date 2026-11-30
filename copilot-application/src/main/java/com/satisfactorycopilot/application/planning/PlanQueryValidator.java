package com.satisfactorycopilot.application.planning;

import com.satisfactorycopilot.application.catalog.MamTree;
import com.satisfactorycopilot.application.planning.InvalidPlanQueryException.Kind;
import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.Item;
import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.domain.Recipe;
import com.satisfactorycopilot.domain.RecipeId;
import com.satisfactorycopilot.domain.Schematic;
import com.satisfactorycopilot.domain.SchematicId;
import com.satisfactorycopilot.solver.PlanMode;
import com.satisfactorycopilot.solver.PlanRequest;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Règles d'une demande de plan (D-17, D-22). Le cas d'usage valide en amont tout ce que {@link PlanRequest} rejetterait :
 * une {@code IllegalArgumentException} du solveur serait un bug de l'application.
 * <p>
 * Toutes les erreurs de forme sont rapportées ensemble ; les références au catalogue ne sont vérifiées que sur une
 * requête bien formée.
 */
final class PlanQueryValidator {

    static final int MIN_TIER = 0;
    static final int MAX_TIER = 9;

    /**
     * Plus grand débit accepté par objectif, en unités/min. Au-delà, le garde-fou de débit du solveur
     * ({@code ProductionPlanner.MAX_THROUGHPUT}, 1e9 /min) prend le plan pour non borné et lève une
     * IllegalStateException, soit un 500 sur une requête du client (revue Dylan Dog). Aucune usine du jeu n'approche
     * ce débit : la carte entière donne au plus 92 100 /min d'une ressource (minerai de fer, map-maxima.json).
     */
    static final double MAX_TARGET = 1e9;

    /**
     * Plafond saisi maximal (D-75). Avec des plafonds proches de 1e9, le bruit du solveur (≈ 1e-7 sur des flux de 1e8
     * à 1e9) fait échouer sa vérification sur des plans valides : un 500 (revue Dylan Dog de D-71). 1e6 reste dix fois
     * au-dessus du plus grand maximum de la carte.
     */
    static final double MAX_LIMIT = 1e6;

    private PlanQueryValidator() {
    }

    static void validate(PlanQuery request, GameCatalog catalog) {
        List<FieldError> invalid = new ArrayList<>();
        checkTargets(request.targets(), invalid);
        checkAlternates(request.alternateRecipeIds(), invalid);
        checkMamResearch(request.mamResearchIds(), invalid);
        checkSchematics(request, invalid);
        checkMode(request.mode(), invalid);
        checkLimits(request.resourceLimits(), invalid);
        if (request.tier() != null && (request.tier() < MIN_TIER || request.tier() > MAX_TIER)) {
            invalid.add(new FieldError("tier",
                    "doit être un entier entre " + MIN_TIER + " et " + MAX_TIER + ", reçu " + request.tier()));
        }
        if (!invalid.isEmpty()) {
            throw new InvalidPlanQueryException(Kind.INVALID_REQUEST, invalid);
        }

        List<FieldError> unknown = new ArrayList<>();
        List<PlanQuery.Target> targets = request.targets();
        for (int i = 0; i < targets.size(); i++) {
            String item = targets.get(i).itemId();
            if (catalog.item(ItemId.of(item)).isEmpty()) {
                unknown.add(new FieldError("targets[" + i + "].itemId", "item inconnu : " + item));
            }
        }
        List<String> alternates = request.alternateRecipeIds() == null ? List.of() : request.alternateRecipeIds();
        for (int i = 0; i < alternates.size(); i++) {
            String id = alternates.get(i);
            Optional<Recipe> recipe = catalog.recipe(RecipeId.of(id));
            String field = "alternateRecipeIds[" + i + "]";
            if (recipe.isEmpty()) {
                unknown.add(new FieldError(field, "recette inconnue : " + id));
            } else if (!recipe.get().alternate()) {
                unknown.add(new FieldError(field, id + " n'est pas une recette alternative"));
            }
        }
        List<String> research = request.mamResearchIds() == null ? List.of() : request.mamResearchIds();
        for (int i = 0; i < research.size(); i++) {
            String id = research.get(i);
            Optional<Schematic> schematic = catalog.schematic(SchematicId.of(id));
            String field = "mamResearchIds[" + i + "]";
            if (schematic.isEmpty()) {
                unknown.add(new FieldError(field, "recherche inconnue : " + id));
            } else if (!MamTree.offered(catalog, schematic.get())) {
                // Milestone, recherche de bâtiment ou d'équipement, FICSMAS : refusés plutôt qu'ignorés (D-95).
                unknown.add(new FieldError(field, id + " n'est pas une recherche du MAM proposée"));
            }
        }
        checkLimitedItems(request.resourceLimits(), catalog, unknown);
        if (!unknown.isEmpty()) {
            throw new InvalidPlanQueryException(Kind.UNKNOWN_REFERENCE, unknown);
        }
    }

    private static void checkMode(String mode, List<FieldError> errors) {
        if (mode != null && Arrays.stream(PlanMode.values()).noneMatch(m -> m.name().equals(mode))) {
            errors.add(new FieldError("mode", "doit valoir FIXED ou MAXIMISE, reçu " + mode));
        }
    }

    private static void checkLimits(List<PlanQuery.Limit> limits, List<FieldError> errors) {
        if (limits == null) {
            return;
        }
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < limits.size(); i++) {
            String path = "resourceLimits[" + i + "]";
            PlanQuery.Limit limit = limits.get(i);
            if (limit == null) {
                errors.add(new FieldError(path, "ne doit pas être nul"));
                continue;
            }
            if (limit.itemId() == null || limit.itemId().isBlank()) {
                errors.add(new FieldError(path + ".itemId", "est obligatoire"));
            } else if (!seen.add(limit.itemId())) {
                errors.add(new FieldError(path + ".itemId", "plafond en double : " + limit.itemId()));
            }
            checkLimitRate(limit.ratePerMinute(), path + ".ratePerMinute", errors);
        }
    }

    /** Comme un objectif, mais 0 est permis : « je n'ai pas cette ressource » (le solveur accepte un plafond nul). */
    private static void checkLimitRate(Double rate, String field, List<FieldError> errors) {
        if (rate == null) {
            errors.add(new FieldError(field, "est obligatoire"));
        } else if (!Double.isFinite(rate)) {
            errors.add(new FieldError(field, "doit être un nombre fini"));
        } else if (rate < 0) {
            errors.add(new FieldError(field, "doit être ≥ 0, reçu " + rate));
        } else if (rate > MAX_LIMIT) {
            errors.add(new FieldError(field, "supérieur au maximum de 1e6 /min, reçu " + rate));
        }
    }

    /** Le solveur n'accepte de plafond que sur une source libre (D-08b) : tout autre item serait une exception. */
    private static void checkLimitedItems(List<PlanQuery.Limit> limits, GameCatalog catalog, List<FieldError> errors) {
        if (limits == null) {
            return;
        }
        Set<ItemId> free = catalog.freeSources().stream().map(Item::id).collect(Collectors.toSet());
        for (int i = 0; i < limits.size(); i++) {
            String id = limits.get(i).itemId();
            String field = "resourceLimits[" + i + "].itemId";
            Optional<Item> item = catalog.item(ItemId.of(id));
            if (item.isEmpty()) {
                errors.add(new FieldError(field, "item inconnu : " + id));
            } else if (item.get().rawResource() && !free.contains(item.get().id())) {
                // Ressource brute extraite par une recette, comme l'eau (D-09) : son nom, pour toute donnée du jeu (D-113).
                errors.add(new FieldError(field, item.get().name() + " (" + id
                        + ") n'a pas de plafond : son extraction est une recette, pas une source libre (D-09)"));
            } else if (!free.contains(item.get().id())) {
                errors.add(new FieldError(field, id + " n'est pas une ressource brute plafonnable"));
            }
        }
    }

    private static void checkTargets(List<PlanQuery.Target> targets, List<FieldError> errors) {
        if (targets == null || targets.isEmpty()) {
            errors.add(new FieldError("targets", "doit contenir au moins un objectif"));
            return;
        }
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < targets.size(); i++) {
            String path = "targets[" + i + "]";
            PlanQuery.Target target = targets.get(i);
            if (target == null) {
                errors.add(new FieldError(path, "ne doit pas être nul"));
                continue;
            }
            if (target.itemId() == null || target.itemId().isBlank()) {
                errors.add(new FieldError(path + ".itemId", "est obligatoire"));
            } else if (!seen.add(target.itemId())) {
                errors.add(new FieldError(path + ".itemId", "objectif en double : " + target.itemId()));
            }
            checkRate(target.ratePerMinute(), path + ".ratePerMinute", errors);
        }
    }

    private static void checkRate(Double rate, String field, List<FieldError> errors) {
        if (rate == null) {
            errors.add(new FieldError(field, "est obligatoire"));
        } else if (!Double.isFinite(rate)) {
            errors.add(new FieldError(field, "doit être un nombre fini"));
        } else if (rate <= 0) {
            errors.add(new FieldError(field, "doit être > 0, reçu " + rate));
        } else if (rate < PlanRequest.MIN_TARGET) {
            errors.add(new FieldError(field, "inférieur au minimum de 1e-6 /min, reçu " + rate));
        } else if (rate > MAX_TARGET) {
            errors.add(new FieldError(field, "supérieur au maximum de 1e9 /min, reçu " + rate));
        }
    }

    private static void checkMamResearch(List<String> research, List<FieldError> errors) {
        if (research == null) {
            return;
        }
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < research.size(); i++) {
            String path = "mamResearchIds[" + i + "]";
            String id = research.get(i);
            if (id == null) {
                errors.add(new FieldError(path, "ne doit pas être nul"));
            } else if (id.isBlank()) {
                // SchematicId refuse un id blanc : sans cette règle, l'IllegalArgumentException finirait en 500.
                errors.add(new FieldError(path, "est obligatoire, reçu une chaîne vide"));
            } else if (!seen.add(id)) {
                errors.add(new FieldError(path, "recherche en double : " + id));
            }
        }
    }

    /** Progression exacte (D-122) : une seule source de progression, et des ids bien formés ; les inconnus sont ignorés. */
    private static void checkSchematics(PlanQuery request, List<FieldError> errors) {
        List<String> schematics = request.schematicIds();
        if (schematics == null) {
            return;
        }
        boolean otherSource = request.tier() != null
                || (request.mamResearchIds() != null && !request.mamResearchIds().isEmpty());
        if (otherSource) {
            errors.add(new FieldError("schematicIds", "La progression vient soit de la sauvegarde (schematicIds), "
                    + "soit du palier et des recherches du MAM, pas des deux."));
        }
        for (int i = 0; i < schematics.size(); i++) {
            String path = "schematicIds[" + i + "]";
            String id = schematics.get(i);
            if (id == null) {
                errors.add(new FieldError(path, "ne doit pas être nul"));
            } else if (id.isBlank()) {
                // SchematicId refuse un id blanc : sans cette règle, l'IllegalArgumentException finirait en 500.
                errors.add(new FieldError(path, "est obligatoire, reçu une chaîne vide"));
            }
        }
    }

    private static void checkAlternates(List<String> alternates, List<FieldError> errors) {
        if (alternates == null) {
            return;
        }
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < alternates.size(); i++) {
            String path = "alternateRecipeIds[" + i + "]";
            String id = alternates.get(i);
            if (id == null) {
                errors.add(new FieldError(path, "ne doit pas être nul"));
            } else if (id.isBlank()) {
                // RecipeId refuse un id blanc : sans cette règle, l'IllegalArgumentException finirait en 500.
                errors.add(new FieldError(path, "est obligatoire, reçu une chaîne vide"));
            } else if (!seen.add(id)) {
                errors.add(new FieldError(path, "alternative en double : " + id));
            }
        }
    }
}
