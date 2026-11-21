package com.satisfactorycopilot.gamedata;

import com.fasterxml.jackson.databind.JsonNode;
import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.Item;
import com.satisfactorycopilot.domain.ItemAmount;
import com.satisfactorycopilot.domain.ItemForm;
import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.domain.Machine;
import com.satisfactorycopilot.domain.MachineId;
import com.satisfactorycopilot.domain.Recipe;
import com.satisfactorycopilot.domain.RecipeId;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Traduit les Docs.json du jeu vers le {@link GameCatalog} du domaine.
 * <p>
 * Toutes les connaissances sur le format du jeu vivent ici : noms des native classes,
 * fluides en litres, établis manuels à ignorer, recettes alternatives déclarées via les schematics.
 */
public final class DocsCatalogLoader {

    /** Ordre significatif : il fixe l'ordre de {@code catalog.machines()}. */
    static final List<String> MACHINE_NATIVE_CLASSES =
            List.of("FGBuildableManufacturer", "FGBuildableManufacturerVariablePower");

    /**
     * Classes natives dont l'absence (renommage par un patch) rendrait le catalogue silencieusement incomplet.
     * Une garde globale ne suffit pas : perdre une seule de ces classes laisserait un catalogue non vide (B-15).
     */
    static final List<String> REQUIRED_NATIVE_CLASSES = List.of(
            "FGRecipe", "FGSchematic", "FGItemDescriptor", "FGResourceDescriptor",
            "FGBuildableManufacturer", "FGBuildableManufacturerVariablePower");

    /**
     * Bâtiments non automatisés pouvant figurer dans {@code mProducedIn} (établis, build gun), relevés sur les
     * données réelles du 2026-11-21. Liste fermée : tout autre nom qui n'est pas une machine est une erreur (B-16).
     */
    static final Set<String> NON_AUTOMATED_BUILDINGS = Set.of(
            "BP_BuildGun_C", "FGBuildGun",
            "BP_WorkBenchComponent_C", "BP_WorkshopComponent_C",
            "FGBuildableAutomatedWorkBench", "Build_AutomatedWorkBench_C");

    /** Type ({@code mType}) des schematics de disque dur qui débloquent les alternatives. */
    static final String ALTERNATE_SCHEMATIC_TYPE = "EST_Alternate";

    /** Préfixe de nom des recettes alternatives dans le jeu ; second signal de B-24b, indépendant des schematics. */
    static final String ALTERNATE_RECIPE_PREFIX = "Recipe_Alternate_";

    /** Le jeu stocke les fluides en litres, le domaine travaille en m³. */
    static final double LITERS_PER_CUBIC_METER = 1000.0;

    private DocsCatalogLoader() {
    }

    /** Charge le catalogue avec les noms anglais du fichier de structure (en-US.json). */
    public static GameCatalog load(Path structureFile) {
        return map(DocsFile.read(structureFile), Optional.empty());
    }

    /**
     * Charge le catalogue depuis en-US.json, avec les noms affichés pris dans un fichier
     * localisé (ex. fr.json). Repli sur l'anglais si un nom manque.
     */
    public static GameCatalog load(Path structureFile, Path localizedNamesFile) {
        return map(DocsFile.read(structureFile), Optional.of(DocsFile.read(localizedNamesFile)));
    }

    static GameCatalog map(DocsFile docs, Optional<DocsFile> localized) {
        requireNativeClasses(docs);
        Map<String, String> names = localized.map(DocsCatalogLoader::displayNames).orElse(Map.of());

        Map<ItemId, Item> items = items(docs, names);
        List<Machine> machines = machines(docs, names);
        Set<MachineId> machineIds = machines.stream().map(Machine::id).collect(Collectors.toSet());
        Set<String> alternates = alternateRecipeClassNames(docs);

        List<Recipe> recipes = new ArrayList<>();
        for (JsonNode node : docs.classes("FGRecipe")) {
            withContext(node, () -> toRecipe(node, items, machineIds, alternates, names)).ifPresent(recipes::add);
        }
        List<Recipe> automated = requireNonEmpty(recipes, "automated recipe");
        requireAlternatesWhenDeclared(docs, automated);
        return rejectedByDomain("GameCatalog", () -> new GameCatalog(items.values(), machines, automated));
    }

    /**
     * Le domaine signale ses invariants violés par {@link IllegalArgumentException}. Lue depuis les fichiers
     * du jeu, une telle donnée est une erreur de format, qu'on rapporte avec la classe concernée.
     */
    private static <T> T rejectedByDomain(String context, Supplier<T> construction) {
        try {
            return construction.get();
        } catch (IllegalArgumentException e) {
            throw new GameDataFormatException(context + ": " + e.getMessage(), e);
        }
    }

    private static <T> T withContext(JsonNode node, Supplier<T> construction) {
        return rejectedByDomain(describe(node), construction);
    }

    private static Map<ItemId, Item> items(DocsFile docs, Map<String, String> names) {
        Map<ItemId, Item> items = new LinkedHashMap<>();
        docs.allClasses()
                .filter(node -> node.has("mForm"))
                .forEach(node -> toForm(requiredText(node, "mForm")).ifPresent(form -> {
                    String className = requiredText(node, "ClassName");
                    Item item = withContext(node, () -> new Item(ItemId.of(className), name(node, names), form,
                            parseInt(node, "mResourceSinkPoints", 0)));
                    if (items.putIfAbsent(item.id(), item) != null) {
                        throw new GameDataFormatException("Item declared twice: " + item.id());
                    }
                }));
        return items;
    }

    private static List<Machine> machines(DocsFile docs, Map<String, String> names) {
        return MACHINE_NATIVE_CLASSES.stream()
                .flatMap(nativeClass -> docs.classes(nativeClass).stream())
                .map(node -> withContext(node, () -> new Machine(
                        MachineId.of(requiredText(node, "ClassName")),
                        name(node, names),
                        parseDouble(node, "mPowerConsumption"))))
                .toList();
    }

    /** Les recettes alternatives sont celles débloquées par un schematic de type EST_Alternate (disques durs). */
    private static Set<String> alternateRecipeClassNames(DocsFile docs) {
        return unlockingSchematicTypes(docs).entrySet().stream()
                .filter(entry -> entry.getValue().contains(ALTERNATE_SCHEMATIC_TYPE))
                .map(Map.Entry::getKey)
                .collect(Collectors.toSet());
    }

    /**
     * Pour chaque recette débloquée, les types ({@code mType}) des schematics qui la débloquent. Lu pour
     * <em>tous</em> les schematics (B-28) : un format cassé doit se voir partout, et l'étape 2 (progression)
     * a besoin de tous les déblocages.
     */
    private static Map<String, Set<String>> unlockingSchematicTypes(DocsFile docs) {
        Map<String, Set<String>> types = new HashMap<>();
        for (JsonNode schematic : docs.classes("FGSchematic")) {
            String type = requiredText(schematic, "mType");
            for (JsonNode unlock : objects(schematic, "mUnlocks")) {
                UnrealStructParser.parseClassNames(optionalText(unlock, "mRecipes"))
                        .forEach(recipe -> types.computeIfAbsent(recipe, k -> new HashSet<>()).add(type));
            }
        }
        return types;
    }

    private static Optional<Recipe> toRecipe(JsonNode node, Map<ItemId, Item> items, Set<MachineId> machineIds,
                                             Set<String> alternates, Map<String, String> names) {
        String className = requiredText(node, "ClassName");
        List<String> buildings = UnrealStructParser.parseClassNames(requiredText(node, "mProducedIn"));
        List<String> unknown = buildings.stream()
                .filter(b -> !machineIds.contains(MachineId.of(b)) && !NON_AUTOMATED_BUILDINGS.contains(b))
                .toList();
        if (!unknown.isEmpty()) {
            throw new GameDataFormatException(className + " is produced in unknown buildings " + unknown
                    + ": new machine type, or new manual workbench to declare?");
        }
        List<MachineId> producedIn = buildings.stream()
                .map(MachineId::of)
                .filter(machineIds::contains)
                .distinct()
                .toList();
        if (producedIn.isEmpty()) {
            return Optional.empty(); // établi manuel, build gun, cosmétique... pas de la production automatisée
        }
        if (producedIn.size() > 1) {
            throw new GameDataFormatException(className + " is produced in several machines: " + producedIn);
        }
        return Optional.of(new Recipe(
                RecipeId.of(className),
                name(node, names),
                producedIn.getFirst(),
                parseDouble(node, "mManufactoringDuration"), // sic : la faute de frappe vient du jeu
                amounts(requiredText(node, "mIngredients"), items, className),
                amounts(requiredText(node, "mProduct"), items, className),
                alternates.contains(className)));
    }

    private static List<ItemAmount> amounts(String raw, Map<ItemId, Item> items, String recipe) {
        return UnrealStructParser.parseItemAmounts(raw).stream()
                .map(amount -> {
                    ItemId id = ItemId.of(amount.className());
                    Item item = items.get(id);
                    if (item == null) {
                        throw new GameDataFormatException(recipe + " references unknown item " + id);
                    }
                    double quantity = item.form().isFluid()
                            ? amount.amount() / LITERS_PER_CUBIC_METER
                            : amount.amount();
                    return new ItemAmount(id, quantity);
                })
                .toList();
    }

    static Optional<ItemForm> toForm(String raw) {
        return switch (raw) {
            case "RF_SOLID" -> Optional.of(ItemForm.SOLID);
            case "RF_LIQUID" -> Optional.of(ItemForm.LIQUID);
            case "RF_GAS" -> Optional.of(ItemForm.GAS);
            case "RF_INVALID" -> Optional.empty(); // bâtiments, véhicules... pas de vrais items
            default -> throw new GameDataFormatException("Unknown item form: " + raw);
        };
    }

    private static Map<String, String> displayNames(DocsFile localized) {
        Map<String, String> names = new HashMap<>();
        localized.allClasses().forEach(node -> {
            String displayName = optionalText(node, "mDisplayName");
            if (!displayName.isBlank()) {
                names.putIfAbsent(requiredText(node, "ClassName"), displayName);
            }
        });
        return names;
    }

    private static String name(JsonNode node, Map<String, String> localizedNames) {
        return localizedNames.getOrDefault(requiredText(node, "ClassName"), requiredText(node, "mDisplayName"));
    }

    /**
     * Champ texte requis. Absent (ex. renommé par un patch) : erreur (B-21), sinon il serait lu comme {@code ""}
     * et viderait silencieusement ingrédients, noms ou déblocages.
     */
    private static String requiredText(JsonNode node, String field) {
        if (node.get(field) == null) {
            throw new GameDataFormatException(describe(node) + "." + field + " is missing: has the game data format changed?");
        }
        return optionalText(node, field);
    }

    /**
     * Champ texte optionnel : {@code ""} s'il est absent. Présent mais pas une chaîne JSON : erreur, car
     * {@code JsonNode.asText} renverrait {@code ""} en silence pour un tableau ou un objet (B-17).
     */
    private static String optionalText(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null) {
            return "";
        }
        if (!value.isTextual()) {
            throw new GameDataFormatException(describe(node) + "." + field + " is not a string but " + value.getNodeType());
        }
        return value.textValue();
    }

    /** Nom de classe pour les messages d'erreur ; ne lève jamais, pour ne pas masquer l'erreur rapportée. */
    private static String describe(JsonNode node) {
        JsonNode className = node.get("ClassName");
        return className != null && className.isTextual() ? className.textValue() : "<class without ClassName>";
    }

    private static double parseDouble(JsonNode node, String field) {
        String raw = requiredText(node, field);
        try {
            return Double.parseDouble(raw);
        } catch (NumberFormatException e) {
            throw new GameDataFormatException(describe(node) + "." + field + " is not a number: " + raw, e);
        }
    }

    /** Champ absent : {@code defaultValue}. Champ présent mais non entier : erreur de format. */
    private static int parseInt(JsonNode node, String field, int defaultValue) {
        if (!node.has(field)) {
            return defaultValue;
        }
        String raw = requiredText(node, field);
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException e) {
            throw new GameDataFormatException(describe(node) + "." + field + " is not an integer: " + raw, e);
        }
    }

    /**
     * Gardes globales : toutes les alternatives passent par le même mécanisme (mType, mUnlocks, mRecipes), donc
     * un changement de format les perd toutes d'un coup. Deux signaux indépendants :
     * <ul>
     *   <li>B-24 : des schematics EST_Alternate existent mais aucune recette n'en sort alternative
     *       ({@code mRecipes} renommé, format des chemins changé…) ;</li>
     *   <li>B-24b : des recettes nommées {@code Recipe_Alternate_*} existent mais aucune n'est alternative.
     *       Ne dépend ni de {@code mType} ni de {@code mUnlocks} : couvre une valeur EST_Alternate renommée,
     *       que B-24 ne voit pas.</li>
     * </ul>
     * Une perte <em>partielle</em> des alternatives n'est pas détectée ici (invariant de déblocage : étape 2).
     */
    private static void requireAlternatesWhenDeclared(DocsFile docs, List<Recipe> recipes) {
        if (recipes.stream().anyMatch(Recipe::alternate)) {
            return;
        }
        boolean declared = docs.classes("FGSchematic").stream()
                .anyMatch(schematic -> ALTERNATE_SCHEMATIC_TYPE.equals(requiredText(schematic, "mType")));
        if (declared) {
            throw new GameDataFormatException("EST_Alternate schematics exist but no automated recipe is alternate: "
                    + "has the unlock format (mUnlocks / mRecipes) changed?");
        }
        if (recipes.stream().anyMatch(r -> r.id().value().startsWith(ALTERNATE_RECIPE_PREFIX))) {
            throw new GameDataFormatException("Automated " + ALTERNATE_RECIPE_PREFIX + "* recipes exist but none is "
                    + "alternate: has the alternate schematic type (EST_Alternate) been renamed?");
        }
    }

    private static void requireNativeClasses(DocsFile docs) {
        for (String nativeClass : REQUIRED_NATIVE_CLASSES) {
            if (docs.classes(nativeClass).isEmpty()) {
                throw new GameDataFormatException("Required native class " + nativeClass
                        + " is missing or empty: has the game data format changed?");
            }
        }
    }

    /** Un renommage de native class ou de champ par un patch viderait silencieusement le catalogue. */
    private static <T extends Collection<?>> T requireNonEmpty(T values, String kind) {
        if (values.isEmpty()) {
            throw new GameDataFormatException("No " + kind + " found: has the game data format changed?");
        }
        return values;
    }

    /**
     * Champ requis tableau d'objets. Un {@code forEach} sur une chaîne ou {@code null} ne parcourrait rien,
     * en silence (B-23).
     */
    private static List<JsonNode> objects(JsonNode node, String field) {
        JsonNode array = node.get(field);
        if (array == null || !array.isArray()) {
            throw new GameDataFormatException(describe(node) + "." + field + " is not an array but "
                    + (array == null ? "missing" : array.getNodeType()));
        }
        List<JsonNode> elements = new ArrayList<>();
        array.forEach(element -> {
            if (!element.isObject()) {
                throw new GameDataFormatException(describe(node) + "." + field + " contains a " + element.getNodeType()
                        + " instead of an object");
            }
            elements.add(element);
        });
        return elements;
    }
}
