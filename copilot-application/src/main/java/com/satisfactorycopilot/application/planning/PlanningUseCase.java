package com.satisfactorycopilot.application.planning;

import com.satisfactorycopilot.application.catalog.CatalogQueries;
import com.satisfactorycopilot.application.catalog.CatalogSource;
import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.domain.Progression;
import com.satisfactorycopilot.domain.Rate;
import com.satisfactorycopilot.domain.Recipe;
import com.satisfactorycopilot.domain.RecipeId;
import com.satisfactorycopilot.domain.Schematic;
import com.satisfactorycopilot.domain.SchematicId;
import com.satisfactorycopilot.domain.SchematicType;
import com.satisfactorycopilot.solver.Infeasible;
import com.satisfactorycopilot.solver.PlanMode;
import com.satisfactorycopilot.solver.PlanRequest;
import com.satisfactorycopilot.solver.PlanResult;
import com.satisfactorycopilot.solver.ProductionPlanner;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Calcul d'un plan, partagé par les adaptateurs entrants (D-58, D-64) : valide la {@link PlanQuery}, la traduit en
 * {@link PlanRequest} et renvoie le {@link PlanResult} du solveur tel quel. Chaque adaptateur fait sa propre
 * traduction du résultat.
 */
public class PlanningUseCase {

    private final CatalogSource catalogSource;
    private final ProductionPlanner planner;

    public PlanningUseCase(CatalogSource catalogSource, ProductionPlanner planner) {
        this.catalogSource = catalogSource;
        this.planner = planner;
    }

    /**
     * Explication française d'un plan impossible, la même pour le REST et le MCP (D-63, D-64). Pour une cible
     * inatteignable, elle nomme aussi les recherches du MAM qui la débloqueraient (D-112).
     *
     * @param text            le texte à montrer, recherches comprises
     * @param missingResearch ces recherches, dans l'ordre d'affichage ; vide si aucune ne suffit ou n'est en cause
     */
    public record Explanation(String text, List<Schematic> missingResearch) {

        public Explanation {
            missingResearch = List.copyOf(missingResearch);
        }
    }

    /** Explique {@code infeasible}, le résultat de {@link #plan} pour {@code query}. */
    public Explanation explain(PlanQuery query, Infeasible infeasible) {
        GameCatalog catalog = catalogSource.catalog();
        List<Schematic> missing = infeasible.reason() == Infeasible.Reason.UNREACHABLE
                ? missingResearch(query) : List.of();
        return new Explanation(InfeasibleExplanation.of(catalog, infeasible,
                missing.stream().map(Schematic::name).toList()), missing);
    }

    /**
     * Recherches du MAM à cocher en plus pour rendre les cibles atteignables (D-112), au même palier et avec les mêmes
     * alternatives. Toutes les recherches proposées non cochées sont d'abord ajoutées : si les cibles restent
     * inatteignables, la cause est ailleurs et la liste est vide. Sinon elles sont retirées une à une, de la dernière
     * à la première dans l'ordre d'affichage, tant que les cibles restent atteignables : il reste un ensemble dont
     * aucune n'est superflue, les premières affichées gardées en cas d'alternative. Les recherches retirées du jeu
     * (« Discontinued - … », D-95) sont essayées en premier au retrait : elles ne restent que si aucune recherche
     * actuelle ne les remplace. Chaque essai n'est que le diagnostic d'atteignabilité du solveur, sans LP.
     */
    List<Schematic> missingResearch(PlanQuery query) {
        // Recherches déjà cochées : en mode schematicIds, ce sont celles de la progression de la sauvegarde.
        Set<String> checked = new HashSet<>(Objects.requireNonNullElse(
                query.schematicIds() != null ? query.schematicIds() : query.mamResearchIds(), List.<String>of()));
        List<Schematic> displayed = new CatalogQueries(catalogSource).mamResearch().stream()
                .flatMap(tree -> tree.researches().stream())
                .map(CatalogQueries.MamResearch::schematic)
                .filter(schematic -> !checked.contains(schematic.id().value()))
                .toList();
        List<Schematic> kept = new ArrayList<>(removalOrder(displayed));
        if (kept.isEmpty() || !reachable(query, kept)) {
            return List.of();
        }
        for (int i = kept.size() - 1; i >= 0; i--) {
            Schematic removed = kept.remove(i);
            if (!reachable(query, kept)) {
                kept.add(i, removed);
            }
        }
        return displayed.stream().filter(kept::contains).toList();
    }

    /**
     * Ordre des retraits, qui partent du dernier : l'ordre d'affichage, les recherches retirées du jeu déplacées à la
     * fin (tri stable), pour qu'elles partent d'abord et qu'une recherche actuelle soit préférée.
     */
    static List<Schematic> removalOrder(List<Schematic> displayed) {
        return displayed.stream().sorted(Comparator.comparing(PlanningUseCase::discontinued)).toList();
    }

    /** Recherche retirée du jeu mais encore dans ses fichiers (D-95) : son nom, non traduit, le dit. */
    private static boolean discontinued(Schematic research) {
        return research.name().startsWith("Discontinued");
    }

    /**
     * Les cibles sont-elles atteignables avec {@code extra} en plus ? La recherche s'ajoute là où la demande lit sa
     * progression : à {@code schematicIds} quand elle est exacte (D-122, {@code mamResearchIds} y est ignoré), sinon à
     * {@code mamResearchIds}.
     */
    private boolean reachable(PlanQuery query, List<Schematic> extra) {
        List<String> added = extra.stream().map(schematic -> schematic.id().value()).toList();
        PlanQuery trial;
        if (query.schematicIds() != null) {
            List<String> schematics = new ArrayList<>(query.schematicIds());
            schematics.addAll(added);
            trial = new PlanQuery(query.targets(), query.alternateRecipeIds(), query.tier(), query.mode(),
                    query.resourceLimits(), query.mamResearchIds(), schematics);
        } else {
            List<String> research = new ArrayList<>(Objects.requireNonNullElse(query.mamResearchIds(), List.<String>of()));
            research.addAll(added);
            trial = new PlanQuery(query.targets(), query.alternateRecipeIds(), query.tier(), query.mode(),
                    query.resourceLimits(), research, null);
        }
        return planner.unreachable(catalogSource.catalog(), toPlanRequest(trial)).isEmpty();
    }

    /**
     * Calcule le plan demandé.
     *
     * @throws InvalidPlanQueryException si la demande enfreint une règle de D-17
     */
    public PlanResult plan(PlanQuery query) {
        GameCatalog catalog = catalogSource.catalog();
        PlanQueryValidator.validate(query, catalog);
        return planner.plan(catalog, toPlanRequest(query));
    }

    /** Demande du solveur, sans validation : la demande est supposée valide (exposée pour les tests des adaptateurs). */
    public PlanRequest toPlanRequest(PlanQuery query) {
        GameCatalog catalog = catalogSource.catalog();
        Map<ItemId, Rate> targets = new LinkedHashMap<>();
        for (PlanQuery.Target target : query.targets()) {
            targets.put(ItemId.of(target.itemId()), Rate.perMinute(target.ratePerMinute()));
        }
        Set<SchematicId> base;
        if (query.schematicIds() != null) {
            // Progression exacte de la sauvegarde (D-122) : ni palier ni recherches saisies. Les ids inconnus sont
            // ignorés. Les schematics d'alternative (disque dur) sont écartés : leur recette ne s'active que cochée
            // dans alternateRecipeIds (D-34) ; celles qu'une recherche du MAM accorde restent automatiques (D-97).
            // La sauvegarde liste aussi ce qu'une alternative accorde (réel : « Quartz purifié » accorde « Silice
            // distillée », un schematic CUSTOM dont la recette n'est pas marquée alternative) : écarté de même, pour que
            // le mode importé se comporte comme le mode manuel.
            Set<SchematicId> known = query.schematicIds().stream().map(SchematicId::of)
                    .filter(id -> catalog.schematic(id).isPresent())
                    .collect(Collectors.toCollection(HashSet::new));
            Set<SchematicId> grantedByAlternates = grantedByAlternates(catalog, known);
            base = known.stream()
                    .filter(id -> catalog.schematic(id).orElseThrow().type() != SchematicType.ALTERNATE)
                    .filter(id -> !grantedByAlternates.contains(id))
                    .collect(Collectors.toCollection(HashSet::new));
        } else {
            int tier = Objects.requireNonNullElse(query.tier(), PlanQuery.DEFAULT_TIER);
            base = new HashSet<>(Progression.upToTier(catalog, tier).unlocked());
            // Les recherches du MAM cochées s'ajoutent au palier, toutes leurs recettes comprises (D-94, D-97).
            for (String research : Objects.requireNonNullElse(query.mamResearchIds(), List.<String>of())) {
                base.add(SchematicId.of(research));
            }
        }
        Progression byTier = new Progression(base);
        // Recettes autorisées : celles du palier et des recherches, plus exactement les alternatives cochées (D-17,
        // « une à une »).
        Set<RecipeId> allowed = catalog.availableRecipes(byTier).stream().map(Recipe::id)
                .collect(Collectors.toCollection(HashSet::new));
        Set<SchematicId> unlocked = new HashSet<>(byTier.unlocked());
        for (String alternate : Objects.requireNonNullElse(query.alternateRecipeIds(), List.<String>of())) {
            Recipe recipe = catalog.recipe(RecipeId.of(alternate)).orElseThrow();
            allowed.add(recipe.id());
            unlocked.addAll(recipe.unlockedBy());
        }
        // Les schematics d'une alternative en débloquent souvent d'autres (schematic CUSTOM du charbon de bois →
        // biocharbon, disque dur à deux recettes) : retirées, sinon le plan utiliserait une recette non cochée.
        Progression progression = new Progression(unlocked);
        Set<RecipeId> excluded = catalog.availableRecipes(progression).stream().map(Recipe::id)
                .filter(id -> !allowed.contains(id))
                .collect(Collectors.toSet());
        PlanRequest request = PlanRequest.of(targets, progression, catalogSource.mapMaxima()).withoutRecipes(excluded);
        if (query.mode() != null) {
            request = request.withMode(PlanMode.valueOf(query.mode()));
        }
        for (PlanQuery.Limit limit : Objects.requireNonNullElse(query.resourceLimits(), List.<PlanQuery.Limit>of())) {
            request = request.withCap(ItemId.of(limit.itemId()), Rate.perMinute(limit.ratePerMinute()));
        }
        return request;
    }

    /**
     * Schematics accordés, de proche en proche, par les schematics ALTERNATE de {@code known} (parcours gardé contre les
     * cycles), sauf ceux de démarrage, acquis d'office. Sur les données réelles, un seul cas, et aucun de ces schematics
     * n'est aussi accordé par un schematic d'un autre type : le cas d'un schematic accordé par une alternative et par
     * une recherche n'est donc pas traité, il resterait écarté.
     */
    private static Set<SchematicId> grantedByAlternates(GameCatalog catalog, Set<SchematicId> known) {
        Set<SchematicId> granted = new HashSet<>();
        Deque<SchematicId> toVisit = new ArrayDeque<>();
        for (SchematicId id : known) {
            Schematic schematic = catalog.schematic(id).orElseThrow();
            if (schematic.type() == SchematicType.ALTERNATE) {
                toVisit.addAll(schematic.grantedSchematics());
            }
        }
        while (!toVisit.isEmpty()) {
            Optional<Schematic> next = catalog.schematic(toVisit.pop());
            if (next.isPresent() && !next.get().starting() && granted.add(next.get().id())) {
                toVisit.addAll(next.get().grantedSchematics());
            }
        }
        return granted;
    }
}
