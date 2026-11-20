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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Traduit les Docs.json du jeu vers le {@link GameCatalog} du domaine.
 * <p>
 * Toutes les connaissances sur le format du jeu vivent ici : noms des native classes,
 * fluides en litres, établis manuels à ignorer, recettes alternatives déclarées via les schematics.
 */
public final class DocsCatalogLoader {

    static final Set<String> MACHINE_NATIVE_CLASSES =
            Set.of("FGBuildableManufacturer", "FGBuildableManufacturerVariablePower");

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
        Map<String, String> names = localized.map(DocsCatalogLoader::displayNames).orElse(Map.of());

        Map<ItemId, Item> items = items(docs, names);
        List<Machine> machines = machines(docs, names);
        Set<MachineId> machineIds = machines.stream().map(Machine::id).collect(Collectors.toSet());
        Set<String> alternates = alternateRecipeClassNames(docs);

        List<Recipe> recipes = new ArrayList<>();
        for (JsonNode node : docs.classes("FGRecipe")) {
            toRecipe(node, items, machineIds, alternates, names).ifPresent(recipes::add);
        }
        return new GameCatalog(items.values(), machines, recipes);
    }

    private static Map<ItemId, Item> items(DocsFile docs, Map<String, String> names) {
        Map<ItemId, Item> items = new HashMap<>();
        docs.allClasses()
                .filter(node -> node.has("mForm"))
                .forEach(node -> toForm(node.path("mForm").asText()).ifPresent(form -> {
                    String className = node.path("ClassName").asText();
                    Item item = new Item(ItemId.of(className), name(node, names), form,
                            node.path("mResourceSinkPoints").asInt(0));
                    items.putIfAbsent(item.id(), item);
                }));
        return items;
    }

    private static List<Machine> machines(DocsFile docs, Map<String, String> names) {
        return MACHINE_NATIVE_CLASSES.stream()
                .flatMap(nativeClass -> docs.classes(nativeClass).stream())
                .map(node -> new Machine(
                        MachineId.of(node.path("ClassName").asText()),
                        name(node, names),
                        parseDouble(node, "mPowerConsumption")))
                .toList();
    }

    /** Les recettes alternatives sont celles débloquées par un schematic de type EST_Alternate (disques durs). */
    private static Set<String> alternateRecipeClassNames(DocsFile docs) {
        return docs.classes("FGSchematic").stream()
                .filter(node -> "EST_Alternate".equals(node.path("mType").asText()))
                .flatMap(node -> stream(node.path("mUnlocks")))
                .flatMap(unlock -> UnrealStructParser.parseClassNames(unlock.path("mRecipes").asText("")).stream())
                .collect(Collectors.toSet());
    }

    private static Optional<Recipe> toRecipe(JsonNode node, Map<ItemId, Item> items, Set<MachineId> machineIds,
                                             Set<String> alternates, Map<String, String> names) {
        String className = node.path("ClassName").asText();
        List<MachineId> producedIn = UnrealStructParser.parseClassNames(node.path("mProducedIn").asText("")).stream()
                .map(MachineId::of)
                .filter(machineIds::contains)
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
                amounts(node.path("mIngredients").asText(""), items, className),
                amounts(node.path("mProduct").asText(""), items, className),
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
            String displayName = node.path("mDisplayName").asText("");
            if (!displayName.isBlank()) {
                names.putIfAbsent(node.path("ClassName").asText(), displayName);
            }
        });
        return names;
    }

    private static String name(JsonNode node, Map<String, String> localizedNames) {
        return localizedNames.getOrDefault(node.path("ClassName").asText(), node.path("mDisplayName").asText());
    }

    private static double parseDouble(JsonNode node, String field) {
        String raw = node.path(field).asText();
        try {
            return Double.parseDouble(raw);
        } catch (NumberFormatException e) {
            throw new GameDataFormatException(node.path("ClassName").asText() + "." + field + " is not a number: " + raw, e);
        }
    }

    private static Stream<JsonNode> stream(JsonNode array) {
        List<JsonNode> list = new ArrayList<>();
        array.forEach(list::add);
        return list.stream();
    }
}
