package com.satisfactorycopilot.application.tools;

import com.satisfactorycopilot.application.catalog.CatalogQueries;
import com.satisfactorycopilot.application.catalog.CatalogSource;
import com.satisfactorycopilot.application.catalog.InvalidCatalogQueryException;
import com.satisfactorycopilot.application.planning.FieldError;
import com.satisfactorycopilot.application.planning.InfeasibleExplanation;
import com.satisfactorycopilot.application.planning.UnboundedExplanation;
import com.satisfactorycopilot.application.planning.InvalidPlanQueryException;
import com.satisfactorycopilot.application.planning.PlanQuery;
import com.satisfactorycopilot.application.planning.PlanningUseCase;
import com.satisfactorycopilot.application.planning.StepOrder;
import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.domain.ItemRate;
import com.satisfactorycopilot.domain.Machine;
import com.satisfactorycopilot.domain.PowerRange;
import com.satisfactorycopilot.domain.Rate;
import com.satisfactorycopilot.domain.Recipe;
import com.satisfactorycopilot.domain.RecipeId;
import com.satisfactorycopilot.domain.Schematic;
import com.satisfactorycopilot.solver.Infeasible;
import com.satisfactorycopilot.solver.Plan;
import com.satisfactorycopilot.solver.PlanResult;
import com.satisfactorycopilot.solver.RecipeUsage;
import com.satisfactorycopilot.solver.Unbounded;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Les outils du copilote (D-59), sans dépendre d'un protocole : arguments JSON → cas d'usage → {@link ToolOutcome}
 * (D-63). Décrits par {@link ToolCatalog} et partagés par les adaptateurs (D-129).
 * Une requête invalide, un plan sans rien de productible et une anomalie sont des erreurs ; un plan partiel et une
 * maximisation non bornée sont des résultats.
 */
public final class CopilotTools {

    static final int DEFAULT_SEARCH_LIMIT = 20;

    private static final Logger LOG = LoggerFactory.getLogger(CopilotTools.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final CatalogSource source;
    private final CatalogQueries queries;
    private final PlanningUseCase planning;

    public CopilotTools(CatalogSource source, CatalogQueries queries, PlanningUseCase planning) {
        this.source = source;
        this.queries = queries;
        this.planning = planning;
    }

    // ---------------------------------------------------------------- search_items

    public ToolOutcome searchItems(Map<String, Object> args) {
        return guarded(() -> {
            Arguments read = new Arguments();
            read.rejectUnknown(args, Set.of("query", "limit"), "");
            String query = read.string(args.get("query"), "query");
            Integer limit = read.integer(args.get("limit"), "limit");
            if (!read.errors().isEmpty()) {
                return invalid("Requête invalide", read.errors());
            }
            List<Map<String, Object>> items = queries.searchItems(query, limit == null ? DEFAULT_SEARCH_LIMIT : limit)
                    .stream()
                    .map(match -> ordered(
                            "id", match.item().id().value(),
                            "name", match.item().name(),
                            "englishName", match.englishName(),
                            "form", match.item().form().name(),
                            "rawResource", match.item().rawResource(),
                            "limitable", match.limitable()))
                    .toList();
            return success(ordered("items", items));
        });
    }

    // ---------------------------------------------------------------- list_alternate_recipes

    public ToolOutcome listAlternateRecipes(Map<String, Object> args) {
        return guarded(() -> {
            Arguments read = new Arguments();
            read.rejectUnknown(args, Set.of("itemId"), "");
            String itemId = read.string(args.get("itemId"), "itemId");
            if (!read.errors().isEmpty()) {
                return invalid("Requête invalide", read.errors());
            }
            GameCatalog catalog = source.catalog();
            List<Map<String, Object>> recipes = queries.alternateRecipes(itemId).stream()
                    .map(recipe -> ordered(
                            "id", recipe.id().value(),
                            "name", recipe.name(),
                            "machine", machine(catalog, recipe),
                            "products", recipe.productRates().stream()
                                    .map(rate -> item(catalog, rate.item())).toList()))
                    .toList();
            return success(ordered("recipes", recipes));
        });
    }

    // ---------------------------------------------------------------- list_mam_research

    /** Les recherches du MAM proposées, groupées par arbre (D-95, D-96), à passer dans {@code mamResearchIds}. */
    public ToolOutcome listMamResearch(Map<String, Object> args) {
        return guarded(() -> {
            Arguments read = new Arguments();
            read.rejectUnknown(args, Set.of(), "");
            if (!read.errors().isEmpty()) {
                return invalid("Requête invalide", read.errors());
            }
            List<Map<String, Object>> trees = queries.mamResearch().stream()
                    .map(tree -> ordered(
                            "id", tree.tree().id(),
                            "name", tree.name(),
                            "researches", tree.researches().stream()
                                    .map(research -> ordered(
                                            "id", research.schematic().id().value(),
                                            "name", research.schematic().name(),
                                            "recipes", research.recipes().stream()
                                                    .map(recipe -> ordered("id", recipe.id().value(),
                                                            "name", recipe.name(), "alternate", recipe.alternate()))
                                                    .toList()))
                                    .toList()))
                    .toList();
            return success(ordered("trees", trees));
        });
    }

    // ---------------------------------------------------------------- plan_production

    public ToolOutcome planProduction(Map<String, Object> args) {
        return guarded(() -> {
            Arguments read = new Arguments();
            PlanQuery query = readPlanQuery(args, read);
            if (!read.errors().isEmpty()) {
                return invalid("Requête invalide", read.errors());
            }
            return solve(query, false);
        });
    }

    /**
     * La variante de l'assistant (D-130, D-138) : seuls {@code targets}, {@code mode} et {@code resourceLimits} sont
     * acceptés, tout autre argument (palier, recherches, alternatives, schematics) est « argument inconnu ». La
     * progression de la sauvegarde est imposée : ses schematics et ses alternatives possédées, jamais de palier. En cas
     * d'échec, l'explication donne les recherches du MAM qui débloqueraient la cible comme un renseignement et non comme
     * des ids à passer : le modèle ne peut pas les passer.
     */
    public ToolOutcome planProduction(Map<String, Object> args, SaveProgress progress) {
        return guarded(() -> {
            Arguments read = new Arguments();
            read.rejectUnknown(args, Set.of("targets", "mode", "resourceLimits"), "");
            List<PlanQuery.Target> targets = rates(args.get("targets"), "targets", read, PlanQuery.Target::new);
            List<PlanQuery.Limit> limits = rates(args.get("resourceLimits"), "resourceLimits", read,
                    PlanQuery.Limit::new);
            String mode = read.string(args.get("mode"), "mode");
            if (!read.errors().isEmpty()) {
                return invalid("Requête invalide", read.errors());
            }
            return solve(new PlanQuery(targets, knownAlternates(progress.alternateRecipeIds()), null, mode, limits,
                    null, distinctSchematics(progress.schematicIds())), true);
        });
    }

    /**
     * La progression vient du client : on ne garde que les alternatives que le catalogue connaît, sans doublon, pour que
     * le plan ne tombe jamais sur une erreur de validation sur un champ que le modèle n'a pas envoyé.
     */
    private List<String> knownAlternates(List<String> ids) {
        GameCatalog catalog = source.catalog();
        return new LinkedHashSet<>(ids).stream()
                .filter(id -> !id.isBlank() && catalog.recipe(RecipeId.of(id)).map(Recipe::alternate).orElse(false))
                .toList();
    }

    /** Les schematics vides ou en double sont écartés ; les inconnus sont déjà ignorés par le plan (D-122). */
    private static List<String> distinctSchematics(List<String> ids) {
        return new LinkedHashSet<>(ids).stream().filter(id -> !id.isBlank()).toList();
    }

    /** Calcule le plan de {@code query}, déjà lue ; {@code forSave} : la variante de l'assistant, sans {@code mamResearchIds}. */
    private ToolOutcome solve(PlanQuery query, boolean forSave) {
        PlanResult result = planning.plan(query);
        String mode = query.mode() == null ? "FIXED" : query.mode();
        GameCatalog catalog = source.catalog();
        Map<ItemId, Rate> limits = limits(query);
        return switch (result) {
            case Plan plan -> success(plan(catalog, plan, "OPTIMAL", mode, limits, null));
            case Infeasible infeasible when infeasible.partial().isPresent() -> success(plan(catalog,
                    infeasible.partial().get(), "PARTIAL", mode, limits,
                    planning.explain(query, infeasible).text()));
            // λ = 0 : aucun plan à montrer, l'IA doit changer sa demande (palier, alternatives, plafonds).
            case Infeasible infeasible -> ToolOutcome.failure("Plan impossible : "
                    + (forSave ? impossibleForSave(query, infeasible) : impossible(query, infeasible)));
            case Unbounded unbounded -> success(ordered(
                    "status", "UNBOUNDED",
                    "mode", mode,
                    "message", UnboundedExplanation.of(catalog, unbounded)));
        };
    }

    private static PlanQuery readPlanQuery(Map<String, Object> args, Arguments read) {
        read.rejectUnknown(args, Set.of("targets", "mode", "tier", "alternateRecipeIds", "resourceLimits",
                "mamResearchIds"), "");
        List<PlanQuery.Target> targets = rates(args.get("targets"), "targets", read, PlanQuery.Target::new);
        List<PlanQuery.Limit> limits = rates(args.get("resourceLimits"), "resourceLimits", read, PlanQuery.Limit::new);
        List<String> alternates = strings(args.get("alternateRecipeIds"), "alternateRecipeIds", read);
        List<String> research = strings(args.get("mamResearchIds"), "mamResearchIds", read);
        return new PlanQuery(targets, alternates, read.integer(args.get("tier"), "tier"),
                read.string(args.get("mode"), "mode"), limits, research);
    }

    /** Liste de chaînes, {@code null} si absente ; un élément d'un autre type est une erreur à son indice. */
    private static List<String> strings(Object value, String path, Arguments read) {
        List<?> raw = read.list(value, path);
        if (raw == null) {
            return null;
        }
        List<String> strings = new ArrayList<>();
        for (int i = 0; i < raw.size(); i++) {
            strings.add(read.string(raw.get(i), path + "[" + i + "]"));
        }
        return strings;
    }

    /** Liste d'objets {@code {itemId, ratePerMinute}} : les objectifs et les plafonds ont la même forme. */
    private static <T> List<T> rates(Object value, String path, Arguments read,
                                     java.util.function.BiFunction<String, Double, T> factory) {
        List<?> raw = read.list(value, path);
        if (raw == null) {
            return null;
        }
        List<T> entries = new ArrayList<>();
        for (int i = 0; i < raw.size(); i++) {
            String entryPath = path + "[" + i + "]";
            Map<String, Object> entry = read.object(raw.get(i), entryPath);
            if (entry == null) {
                entries.add(null);
                continue;
            }
            read.rejectUnknown(entry, Set.of("itemId", "ratePerMinute"), entryPath + ".");
            entries.add(factory.apply(read.string(entry.get("itemId"), entryPath + ".itemId"),
                    read.number(entry.get("ratePerMinute"), entryPath + ".ratePerMinute")));
        }
        return entries;
    }

    /** Plafond en vigueur pour chaque source libre : celui saisi, sinon le maximum de la carte (D-08b). */
    private Map<ItemId, Rate> limits(PlanQuery query) {
        Map<ItemId, Rate> limits = new LinkedHashMap<>(source.mapMaxima());
        if (query.resourceLimits() != null) {
            query.resourceLimits().forEach(l -> limits.put(ItemId.of(l.itemId()), Rate.perMinute(l.ratePerMinute())));
        }
        return limits;
    }

    private static Map<String, Object> plan(GameCatalog catalog, Plan plan, String status, String mode,
                                            Map<ItemId, Rate> limits, String message) {
        Map<String, Object> out = ordered("status", status, "mode", mode, "scale", plan.scale());
        if (message != null) {
            out.put("message", message);
        }
        out.put("targets", plan.targets().entrySet().stream()
                .map(e -> rate(catalog, e.getKey(), e.getValue().perMinute())).toList());
        out.put("bottlenecks", plan.bottlenecks().stream()
                .map(b -> {
                    Map<String, Object> bottleneck = ordered("kind", b.kind().name());
                    bottleneck.putAll(item(catalog, b.item()));
                    return bottleneck;
                }).toList());

        Map<RecipeId, RecipeUsage> usages = plan.recipes().stream()
                .collect(Collectors.toMap(u -> u.recipe().id(), Function.identity()));
        List<RecipeId> order = StepOrder.of(plan.recipes().stream().map(u -> u.recipe().id()).toList(),
                plan.graph().edges());
        out.put("steps", order.stream().map(id -> step(catalog, usages.get(id))).toList());

        // L'eau synthétique est une étape (sa recette), pas une ressource brute : elle n'est pas dans extraction.
        out.put("rawResources", plan.extraction().entrySet().stream()
                .filter(e -> e.getValue().perMinute() > 0)
                .map(e -> {
                    Map<String, Object> resource = rate(catalog, e.getKey(), e.getValue().perMinute());
                    Rate limit = limits.get(e.getKey());
                    resource.put("limitPerMinute", limit == null ? null : limit.perMinute());
                    return resource;
                }).toList());
        out.put("byproducts", plan.surplus().values().stream()
                .map(s -> {
                    Map<String, Object> byproduct = rate(catalog, s.item(), s.rate().perMinute());
                    byproduct.put("sinkPointsPerMinute", s.sinkPointsPerMinute());
                    return byproduct;
                }).toList());

        long atProposal = plan.recipes().stream().mapToLong(RecipeUsage::roundedMachines).sum();
        out.put("summary", ordered(
                "powerMW", power(plan.power().clocked()),
                "machines", plan.machines(),
                "machinesAtProposal", atProposal,
                "sinkPointsPerMinute", plan.sinkPointsPerMinute()));
        return out;
    }

    private static Map<String, Object> step(GameCatalog catalog, RecipeUsage usage) {
        Recipe recipe = usage.recipe();
        return ordered(
                "recipe", ordered("id", recipe.id().value(), "name", recipe.name(), "alternate", recipe.alternate()),
                "machine", machine(catalog, recipe),
                "machines", usage.machines(),
                "proposal", ordered("count", usage.roundedMachines(), "clockPercent", usage.clockPercent()),
                "inputs", rates(catalog, recipe.ingredientRates(), usage.machines()),
                "outputs", rates(catalog, recipe.productRates(), usage.machines()));
    }

    /** Débits bruts d'une étape : débit d'une machine à 100 % × nombre exact de machines (D-20). */
    private static List<Map<String, Object>> rates(GameCatalog catalog, List<ItemRate> perMachine, double machines) {
        return perMachine.stream().map(r -> rate(catalog, r.item(), r.rate().perMinute() * machines)).toList();
    }

    private static Map<String, Object> rate(GameCatalog catalog, ItemId id, double perMinute) {
        Map<String, Object> rate = item(catalog, id);
        rate.put("ratePerMinute", perMinute);
        return rate;
    }

    private static Map<String, Object> item(GameCatalog catalog, ItemId id) {
        // Le catalogue est cohérent et le plan n'utilise que ses items : orElseThrow ne peut échouer que sur un bug.
        return ordered("id", id.value(), "name", catalog.item(id).orElseThrow().name());
    }

    private static Map<String, Object> machine(GameCatalog catalog, Recipe recipe) {
        Machine machine = catalog.machine(recipe.machine()).orElseThrow();
        return ordered("id", machine.id().value(), "name", machine.name());
    }

    private static Map<String, Object> power(PowerRange range) {
        return ordered("min", range.minMW(), "max", range.maxMW());
    }

    /**
     * Texte d'un plan impossible ; s'il manque des recherches du MAM, une dernière ligne donne leurs ids, pour que
     * l'IA relance avec {@code mamResearchIds} sans lire {@code list_mam_research} (D-112).
     */
    private String impossible(PlanQuery query, Infeasible infeasible) {
        PlanningUseCase.Explanation explanation = planning.explain(query, infeasible);
        if (explanation.missingResearch().isEmpty()) {
            return explanation.text();
        }
        return explanation.text() + "\nmamResearchIds à ajouter : " + explanation.missingResearch().stream()
                .map(schematic -> schematic.id().value()).collect(Collectors.joining(", "));
    }

    /**
     * Texte d'un plan impossible pour l'assistant : la cause, puis, s'il manque des recherches du MAM, leurs noms sur une
     * dernière ligne, sans ids ni consigne de cocher (D-112, D-130).
     */
    private String impossibleForSave(PlanQuery query, Infeasible infeasible) {
        PlanningUseCase.Explanation explanation = planning.explain(query, infeasible);
        if (explanation.missingResearch().isEmpty()) {
            return explanation.text();
        }
        List<String> names = explanation.missingResearch().stream().map(Schematic::name).toList();
        return InfeasibleExplanation.cause(source.catalog(), infeasible, names)
                + "\nRecherches du MAM qui débloqueraient la cible (pas encore faites) : " + String.join(", ", names);
    }

    // ---------------------------------------------------------------- outils communs

    /**
     * Traduit les erreurs d'un outil en réponse {@code isError}, rendue à l'IA (D-63) : erreurs de saisie nommées par
     * champ, tout le reste en « Erreur interne du serveur. », sans détail, trace sur stderr. Un débordement de pile ou
     * un manque de mémoire y passent aussi (D-111) : la pile de l'appel est déroulée, le serveur peut répondre ; les
     * autres {@link Error} (liaison, assertion) signalent un jar cassé et sortent.
     */
    static ToolOutcome guarded(Supplier<ToolOutcome> tool) {
        try {
            return tool.get();
        } catch (InvalidPlanQueryException e) {
            return invalid(switch (e.kind()) {
                case INVALID_REQUEST -> "Requête invalide";
                case UNKNOWN_REFERENCE -> "Référence inconnue";
            }, e.errors());
        } catch (InvalidCatalogQueryException e) {
            return ToolOutcome.failure("Requête invalide :\n- " + e.getMessage());
        } catch (RuntimeException | StackOverflowError | OutOfMemoryError e) {
            // Trace dans le log de l'adaptateur (stderr pour le MCP, jamais stdout : D-61).
            LOG.error("Erreur interne pendant un appel d'outil", e);
            return ToolOutcome.failure("Erreur interne du serveur.");
        }
    }

    private static ToolOutcome invalid(String title, List<FieldError> errors) {
        return ToolOutcome.failure(title + " :\n" + errors.stream()
                .map(error -> "- " + error.field() + " : " + error.message())
                .collect(Collectors.joining("\n")));
    }

    private static ToolOutcome success(Map<String, Object> structured) {
        return ToolOutcome.success(structured, JSON.writeValueAsString(structured));
    }

    /** Objet JSON aux clés dans l'ordre donné, valeurs {@code null} permises. */
    private static Map<String, Object> ordered(Object... keysAndValues) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < keysAndValues.length; i += 2) {
            map.put((String) keysAndValues[i], keysAndValues[i + 1]);
        }
        return map;
    }
}
