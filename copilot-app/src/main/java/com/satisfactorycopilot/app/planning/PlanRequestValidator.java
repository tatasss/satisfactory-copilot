package com.satisfactorycopilot.app.planning;

import com.satisfactorycopilot.app.api.dto.FieldErrorDto;
import com.satisfactorycopilot.app.api.dto.PlanRequestDto;
import com.satisfactorycopilot.app.api.dto.TargetDto;
import com.satisfactorycopilot.app.planning.InvalidPlanRequestException.Kind;
import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.domain.Recipe;
import com.satisfactorycopilot.domain.RecipeId;
import com.satisfactorycopilot.solver.PlanRequest;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Règles de {@code POST /api/plans} (D-17, D-22). L'API valide en amont tout ce que {@link PlanRequest} rejetterait :
 * une {@code IllegalArgumentException} du solveur serait un bug de l'API.
 * <p>
 * Toutes les erreurs de forme sont rapportées ensemble ; les références au catalogue ne sont vérifiées que sur une
 * requête bien formée.
 */
final class PlanRequestValidator {

    static final int MIN_TIER = 0;
    static final int MAX_TIER = 9;

    /**
     * Plus grand débit accepté par objectif, en unités/min. Au-delà, le garde-fou de débit du solveur
     * ({@code ProductionPlanner.MAX_THROUGHPUT}, 1e9 /min) prend le plan pour non borné et lève une
     * IllegalStateException, soit un 500 sur une requête du client (revue Dylan Dog). Aucune usine du jeu n'approche
     * ce débit : la carte entière donne au plus 92 100 /min d'une ressource (minerai de fer, map-maxima.json).
     */
    static final double MAX_TARGET = 1e9;

    private PlanRequestValidator() {
    }

    static void validate(PlanRequestDto request, GameCatalog catalog) {
        List<FieldErrorDto> invalid = new ArrayList<>();
        checkTargets(request.targets(), invalid);
        checkAlternates(request.alternateRecipeIds(), invalid);
        if (request.tier() != null && (request.tier() < MIN_TIER || request.tier() > MAX_TIER)) {
            invalid.add(new FieldErrorDto("tier",
                    "doit être un entier entre " + MIN_TIER + " et " + MAX_TIER + ", reçu " + request.tier()));
        }
        if (!invalid.isEmpty()) {
            throw new InvalidPlanRequestException(Kind.INVALID_REQUEST, invalid);
        }

        List<FieldErrorDto> unknown = new ArrayList<>();
        List<TargetDto> targets = request.targets();
        for (int i = 0; i < targets.size(); i++) {
            String item = targets.get(i).itemId();
            if (catalog.item(ItemId.of(item)).isEmpty()) {
                unknown.add(new FieldErrorDto("targets[" + i + "].itemId", "item inconnu : " + item));
            }
        }
        List<String> alternates = request.alternateRecipeIds() == null ? List.of() : request.alternateRecipeIds();
        for (int i = 0; i < alternates.size(); i++) {
            String id = alternates.get(i);
            Optional<Recipe> recipe = catalog.recipe(RecipeId.of(id));
            String field = "alternateRecipeIds[" + i + "]";
            if (recipe.isEmpty()) {
                unknown.add(new FieldErrorDto(field, "recette inconnue : " + id));
            } else if (!recipe.get().alternate()) {
                unknown.add(new FieldErrorDto(field, id + " n'est pas une recette alternative"));
            }
        }
        if (!unknown.isEmpty()) {
            throw new InvalidPlanRequestException(Kind.UNKNOWN_REFERENCE, unknown);
        }
    }

    private static void checkTargets(List<TargetDto> targets, List<FieldErrorDto> errors) {
        if (targets == null || targets.isEmpty()) {
            errors.add(new FieldErrorDto("targets", "doit contenir au moins un objectif"));
            return;
        }
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < targets.size(); i++) {
            String path = "targets[" + i + "]";
            TargetDto target = targets.get(i);
            if (target == null) {
                errors.add(new FieldErrorDto(path, "ne doit pas être nul"));
                continue;
            }
            if (target.itemId() == null || target.itemId().isBlank()) {
                errors.add(new FieldErrorDto(path + ".itemId", "est obligatoire"));
            } else if (!seen.add(target.itemId())) {
                errors.add(new FieldErrorDto(path + ".itemId", "objectif en double : " + target.itemId()));
            }
            checkRate(target.ratePerMinute(), path + ".ratePerMinute", errors);
        }
    }

    private static void checkRate(Double rate, String field, List<FieldErrorDto> errors) {
        if (rate == null) {
            errors.add(new FieldErrorDto(field, "est obligatoire"));
        } else if (!Double.isFinite(rate)) {
            errors.add(new FieldErrorDto(field, "doit être un nombre fini"));
        } else if (rate <= 0) {
            errors.add(new FieldErrorDto(field, "doit être > 0, reçu " + rate));
        } else if (rate < PlanRequest.MIN_TARGET) {
            errors.add(new FieldErrorDto(field, "inférieur au minimum de 1e-6 /min, reçu " + rate));
        } else if (rate > MAX_TARGET) {
            errors.add(new FieldErrorDto(field, "supérieur au maximum de 1e9 /min, reçu " + rate));
        }
    }

    private static void checkAlternates(List<String> alternates, List<FieldErrorDto> errors) {
        if (alternates == null) {
            return;
        }
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < alternates.size(); i++) {
            String path = "alternateRecipeIds[" + i + "]";
            String id = alternates.get(i);
            if (id == null) {
                errors.add(new FieldErrorDto(path, "ne doit pas être nul"));
            } else if (id.isBlank()) {
                // RecipeId refuse un id blanc : sans cette règle, l'IllegalArgumentException finirait en 500.
                errors.add(new FieldErrorDto(path, "est obligatoire, reçu une chaîne vide"));
            } else if (!seen.add(id)) {
                errors.add(new FieldErrorDto(path, "alternative en double : " + id));
            }
        }
    }
}
