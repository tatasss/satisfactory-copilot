package com.satisfactorycopilot.application.assistant;

import com.satisfactorycopilot.application.factory.FactoryReport;
import com.satisfactorycopilot.application.factory.FactoryReport.UnderusedGroup;
import com.satisfactorycopilot.application.factory.FactoryReport.UnderusedMachine;
import com.satisfactorycopilot.application.tools.CopilotTools;
import com.satisfactorycopilot.application.tools.SaveProgress;
import com.satisfactorycopilot.application.tools.ToolCatalog;
import com.satisfactorycopilot.application.tools.ToolDefinition;
import com.satisfactorycopilot.application.tools.ToolOutcome;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Les cinq outils de l'assistant pour une sauvegarde (D-129, D-130, D-138). Les trois premiers sont ceux du catalogue
 * partagé, avec des descriptions qui ne parlent pas d'ids que le modèle ne peut pas passer ; {@code plan_production} est
 * la variante qui impose la progression du rapport ; {@code factory_machines} lit le détail d'un groupe du condensé
 * ({@link FactoryDigest}). Les définitions sont celles de {@code ToolCatalog}, adaptées ici : l'adaptateur du modèle
 * ne fait que les traduire.
 */
public final class AssistantTools {

    /** Machines rendues au plus par appel de {@code factory_machines} (D-138). */
    static final int MAX_MACHINES = 50;

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Pattern GROUP = Pattern.compile("G(\\d{1,9})");
    private static final String NL = String.valueOf((char) 10);

    private AssistantTools() {
    }

    /** Les cinq outils, toujours dans le même ordre (le cache du prompt en dépend, D-133). */
    public static List<ToolDefinition> forSave(CopilotTools tools, FactoryReport report) {
        List<ToolDefinition> shared = ToolCatalog.all(tools);
        SaveProgress progress = new SaveProgress(report.progress().schematicIds(),
                report.progress().alternateRecipeIds());
        return List.of(
                shared("search_items", shared),
                redescribed(shared("list_alternate_recipes", shared), ALTERNATES_DESCRIPTION),
                redescribed(shared("list_mam_research", shared), MAM_DESCRIPTION),
                planProduction(shared("plan_production", shared), tools, progress),
                factoryMachines(report));
    }

    private static ToolDefinition shared(String name, List<ToolDefinition> definitions) {
        return definitions.stream().filter(definition -> definition.name().equals(name)).findFirst().orElseThrow();
    }

    private static ToolDefinition redescribed(ToolDefinition tool, String description) {
        return new ToolDefinition(tool.name(), tool.title(), description, tool.inputSchema(), tool.outputSchema(),
                tool.handler());
    }

    // --- plan_production : la variante

    private static ToolDefinition planProduction(ToolDefinition shared, CopilotTools tools, SaveProgress progress) {
        return new ToolDefinition(shared.name(), shared.title(), PLAN_DESCRIPTION, planInput(shared.inputSchema()),
                shared.outputSchema(), args -> tools.planProduction(args, progress));
    }

    /** Le schéma du catalogue sans les trois champs de progression : le texte des autres champs reste le sien. */
    private static String planInput(String shared) {
        ObjectNode schema = (ObjectNode) JSON.readTree(shared);
        ((ObjectNode) schema.get("properties")).remove(List.of("tier", "alternateRecipeIds", "mamResearchIds"));
        return JSON.writeValueAsString(schema);
    }

    private static final String ALTERNATES_DESCRIPTION = """
            List the alternate recipes of the game (unlocked by hard drives), sorted by name. Pass itemId to keep \
            only those that produce that item. This is the catalogue of what exists, not what the player owns: \
            plan_production already uses the alternates the player owns, and no others. Use it to suggest an \
            alternate the player could look for.""";

    private static final String MAM_DESCRIPTION = """
            List the MAM research that exists in the game, grouped by research tree (Sulfur, Caterium, Mycelia...), \
            with the production recipes each one unlocks. Only research that unlocks at least one production \
            recipe is listed. This is what exists, not what the player has done: plan_production follows the \
            player's real progression. Use it to tell the player which research would unlock a recipe.""";

    private static final String PLAN_DESCRIPTION = """
            Compute an optimal production plan for the player's factory with a linear-programming solver: recipes, \
            machine counts (with a whole-machine proposal at a clock speed), raw resources, by-products and power. \
            The plan follows the player's real progression, read from the save: it only uses the milestones, MAM \
            research and alternate recipes the player already has, so there is nothing to choose or pass. mode \
            FIXED (default): targets are rates per minute to reach exactly; if the resource limits cannot sustain \
            them, status is PARTIAL with the reachable share (scale) and the bottlenecks. mode MAXIMISE: targets \
            are proportions, and the plan is the largest multiple (scale) the resource limits allow; UNBOUNDED \
            means nothing limits it. resourceLimits caps raw resource extraction per minute, from 0 (the player has \
            none) to 1e6; resources left out use the whole map's maximum, so cap every resource the player can \
            really extract. If a target cannot be produced, the error names the MAM research that would unlock it \
            and that the player has not done yet. Item names in the result are in French.""";

    // --- factory_machines

    private static final String MACHINES_DESCRIPTION = """
            List the machines of one group of underused machines from the factory digest (G1, G2...): for each, its \
            productivity and clock speed (ratios, 1 = 100 %), the cause of the underuse (INPUT_MISSING with the id \
            of the missing item in causeItem, OUTPUT_BLOCKED, or null when no cause can be read) and its position \
            in metres. At most 50 machines per call, the least productive first; total is the size of the group.""";

    private static final String MACHINES_INPUT = """
            {"type": "object", "properties": {
              "group": {"type": "string", "description": "Group number from the digest, such as G3"}},
             "required": ["group"], "additionalProperties": false}""";

    private static final String MACHINES_OUTPUT = """
            {"type": "object", "properties": {
              "group": {"type": "string"}, "machine": {"type": "string"},
              "recipe": {"type": ["string", "null"]}, "resource": {"type": ["string", "null"]},
              "total": {"type": "integer"},
              "machines": {"type": "array", "items": {"type": "object", "properties": {
                "productivity": {"type": "number"}, "clock": {"type": "number"},
                "cause": {"type": ["string", "null"]}, "causeItem": {"type": "string"},
                "x": {"type": "integer"}, "y": {"type": "integer"}, "z": {"type": "integer"}}}}},
             "required": ["group", "machine", "total", "machines"]}""";

    private static ToolDefinition factoryMachines(FactoryReport report) {
        return new ToolDefinition("factory_machines", "Factory machines", MACHINES_DESCRIPTION, MACHINES_INPUT,
                MACHINES_OUTPUT, args -> machines(report, args));
    }

    private static ToolOutcome machines(FactoryReport report, Map<String, Object> args) {
        List<String> errors = new ArrayList<>();
        args.keySet().stream().filter(key -> !key.equals("group")).sorted()
                .forEach(key -> errors.add("- " + key + " : argument inconnu"));
        Object value = args.get("group");
        if (value == null) {
            errors.add("- group : est obligatoire");
        } else if (!(value instanceof String)) {
            errors.add("- group : doit être une chaîne");
        }
        if (!errors.isEmpty()) {
            return failure("Requête invalide :" + NL + String.join(NL, errors));
        }
        String asked = (String) value;
        Matcher matcher = GROUP.matcher(asked.strip().toUpperCase(Locale.ROOT));
        List<UnderusedGroup> groups = report.underused();
        int index = matcher.matches() ? Integer.parseInt(matcher.group(1)) - 1 : -1;
        if (index < 0 || index >= groups.size()) {
            return failure("Groupe inconnu : « " + asked + " »" + switch (groups.size()) {
                case 0 -> " : aucune machine sous-utilisée dans cette usine.";
                case 1 -> ". Groupe valide : " + FactoryDigest.groupId(0) + ".";
                default -> ". Groupes valides : " + FactoryDigest.groupId(0) + " à "
                        + FactoryDigest.groupId(groups.size() - 1) + ".";
            });
        }
        UnderusedGroup group = groups.get(index);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("group", FactoryDigest.groupId(index));
        out.put("machine", group.machineName() != null ? group.machineName() : group.machineId());
        out.put("recipe", group.recipeName());
        out.put("resource", group.resourceItemId());
        out.put("total", group.count());
        out.put("machines", group.machines().stream().limit(MAX_MACHINES).map(AssistantTools::machine).toList());
        return new ToolOutcome(out, JSON.writeValueAsString(out), false);
    }

    private static Map<String, Object> machine(UnderusedMachine machine) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("productivity", ratio(machine.productivity()));
        out.put("clock", ratio(machine.clock()));
        out.put("cause", machine.cause() == null ? null : machine.cause().name());
        if (machine.causeItemId() != null) {
            out.put("causeItem", machine.causeItemId());
        }
        out.put("x", metres(machine.position().x()));
        out.put("y", metres(machine.position().y()));
        out.put("z", metres(machine.position().z()));
        return out;
    }

    /** Un rapport (1 = 100 %) à trois décimales : « 0.205 », jamais de bruit de flottant. */
    private static double ratio(double value) {
        double rounded = Math.round(value * 1000) / 1000.0;
        return rounded == 0 ? 0.0 : rounded;
    }

    /** La sauvegarde est en centimètres : mètres arrondis, comme l'écran du tableau de bord. */
    private static long metres(double centimetres) {
        return Math.round(centimetres / 100);
    }

    private static ToolOutcome failure(String message) {
        return new ToolOutcome(null, message, true);
    }
}
