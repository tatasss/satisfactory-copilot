package com.satisfactorycopilot.gamedata;

import com.fasterxml.jackson.annotation.JsonProperty;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DatabindException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.cfg.CoercionAction;
import tools.jackson.databind.cfg.CoercionInputShape;
import tools.jackson.databind.exc.MismatchedInputException;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.type.LogicalType;
import com.satisfactorycopilot.domain.SchematicType;

import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * Décode les classes d'un Docs.json vers des records ({@link DocsItem}, {@link DocsRecipe}…) et valide leur
 * <strong>forme</strong> : classes natives requises, champs requis, types, {@code null} explicites, monde fermé de
 * {@code mProducedIn}. Le mapping vers le domaine ({@link DocsCatalogLoader}) part de records déjà valides (S2-1).
 * <p>
 * Chaque erreur nomme le fichier, la native class, la position de la classe et son {@code ClassName} (E-03).
 */
final class DocsDecoder {

    static final String FIXED_MACHINES = "FGBuildableManufacturer";
    static final String VARIABLE_MACHINES = "FGBuildableManufacturerVariablePower";
    static final String RAW_RESOURCES = "FGResourceDescriptor";
    static final String CUSTOMIZATION_RECIPES = "FGCustomizationRecipe";
    static final String WATER_PUMPS = "FGBuildableWaterPump";
    /** Bâtiments sans recette dont on lit {@code mPowerConsumption} : extracteurs, puits, pompes de pipeline (D-124). */
    static final List<String> CONSUMER_BUILDINGS = List.of(
            "FGBuildableResourceExtractor", "FGBuildableFrackingExtractor", "FGBuildableFrackingActivator",
            "FGBuildablePipelinePump");
    /** Générateurs : chargés avec une puissance consommée nulle, sans lire leur production (D-124). */
    static final List<String> GENERATOR_BUILDINGS = List.of(
            "FGBuildableGeneratorFuel", "FGBuildableGeneratorNuclear", "FGBuildableGeneratorGeoThermal");
    /** Seule ressource que l'extracteur d'eau peut extraire (E-19). */
    static final String WATER = "Desc_Water_C";

    /**
     * Classes natives dont l'absence (renommage par un patch) rendrait le catalogue silencieusement incomplet.
     * Une garde globale ne suffit pas : perdre une seule de ces classes laisserait un catalogue non vide (B-15).
     */
    static final List<String> REQUIRED_NATIVE_CLASSES = List.of(
            "FGRecipe", "FGSchematic", "FGItemDescriptor", RAW_RESOURCES, FIXED_MACHINES, VARIABLE_MACHINES,
            CUSTOMIZATION_RECIPES, // 106 cibles de déblocage réelles sont cosmétiques (T3)
            WATER_PUMPS); // machine fixe et recette d'extraction synthétique de l'eau (T5)

    /**
     * Bâtiments non automatisés pouvant figurer dans {@code mProducedIn} (établis, build gun), relevés sur les
     * données réelles du 2026-11-21. Liste fermée : tout autre nom qui n'est pas une machine est une erreur (B-16).
     */
    static final Set<String> NON_AUTOMATED_BUILDINGS = Set.of(
            "BP_BuildGun_C", "FGBuildGun",
            "BP_WorkBenchComponent_C", "BP_WorkshopComponent_C",
            "FGBuildableAutomatedWorkBench", "Build_AutomatedWorkBench_C");

    private static final String NON_ITEM_FORM = "RF_INVALID";

    /**
     * Monde fermé sur la classe des entrées de déblocage (E-10), relevé du 2026-11-21. Celles-ci débloquent des
     * recettes et exigent {@code mRecipes} ; les autres sont ignorées ; toute classe inconnue est une erreur.
     */
    static final Set<String> RECIPE_UNLOCK_CLASSES = Set.of("BP_UnlockRecipe_C", "BP_UnlockBlueprints_C");

    /** Classe de déblocage qui accorde d'autres schematics (T3b, 44 entrées réelles, 130 liens). */
    static final String SCHEMATIC_UNLOCK_CLASS = "BP_UnlockSchematic_C";

    static final Set<String> OTHER_UNLOCK_CLASSES = Set.of(
            "BP_UnlockScannableResource_C", "BP_UnlockEmote_C", "BP_UnlockArmEquipmentSlot_C", "BP_UnlockInventorySlot_C",
            "BP_UnlockItemDescriptor_C", "FGUnlockTape", "BP_UnlockInfoOnly_C",
            "BP_UnlockCustomizer_C", "BP_UnlockScannableObject_C", "BP_UnlockGiveItem_C", "BP_UnlockCheckmark_C",
            "FGUnlockCustomization", "BP_UnlockBuildOverclock_C", "BP_UnlockCircuitDaisyChaining_C",
            "BP_UnlockBuildProductionBoost_C", "BP_UnlockCentralStorageUploadSpeed_C", "BP_UnlockCentralStorageItemLimit_C",
            "BP_UnlockCentralStorageUploadSlots_C", "BP_UnlockMap_C", "BP_UnlockBuildEfficiency_C");

    /** {@code mRelevantEvents} : vide, ou liste Unreal d'énumérations {@code (EV_Christmas,…)} (E-13). */
    private static final Pattern EVENT_LIST = Pattern.compile("|\\(EV_\\w+(,EV_\\w+)*\\)");

    /** Monde fermé sur {@code mType} (E-09) : les 8 types du jeu au 2026-11-21. Tout autre type est une erreur. */
    static final Map<String, SchematicType> SCHEMATIC_TYPES = Map.of(
            "EST_Milestone", SchematicType.MILESTONE,
            "EST_MAM", SchematicType.MAM,
            "EST_Alternate", SchematicType.ALTERNATE,
            "EST_Custom", SchematicType.CUSTOM,
            "EST_Tutorial", SchematicType.TUTORIAL,
            "EST_ResourceSink", SchematicType.RESOURCE_SINK,
            "EST_Customization", SchematicType.CUSTOMIZATION,
            "EST_HardDrive", SchematicType.HARD_DRIVE);

    /** Le jeu écrit tous ses scalaires en chaînes : un nombre ou un booléen JSON est un changement de format. */
    private static final ObjectMapper MAPPER = strictMapper();

    private DocsDecoder() {
    }

    /** Décode un fichier de structure (en-US.json). */
    static DecodedDocs decode(DocsFile docs) {
        requireNativeClasses(docs);
        Set<String> rawResourceNames = new HashSet<>();
        List<DocsItem> items = items(docs, rawResourceNames);
        List<DocsMachine> fixed = bindAll(docs, FIXED_MACHINES, DocsMachine.class);
        List<DocsMachine> variable = bindAll(docs, VARIABLE_MACHINES, DocsMachine.class);
        Set<String> machineNames = new HashSet<>();
        fixed.forEach(m -> machineNames.add(m.className()));
        variable.forEach(m -> machineNames.add(m.className()));
        Set<String> knownRecipes = new HashSet<>();
        Set<String> variableMachineNames = new HashSet<>();
        variable.forEach(m -> variableMachineNames.add(m.className()));
        Map<String, List<String>> manualProducts = new HashMap<>();
        List<DecodedDocs.DecodedRecipe> automated = automatedRecipes(docs, machineNames, variableMachineNames, knownRecipes,
                manualProducts);
        bindAll(docs, CUSTOMIZATION_RECIPES, DocsCustomizationRecipe.class).forEach(c -> knownRecipes.add(c.className()));
        List<DocsWaterPump> pumps = waterPumps(docs);
        Map<String, List<String>> buildRecipes = new HashMap<>();
        for (DocsWaterPump pump : pumps) {
            String descriptor = buildingDescriptor(pump.className());
            buildRecipes.put(pump.className(), manualProducts.entrySet().stream()
                    .filter(e -> e.getValue().contains(descriptor)).map(Map.Entry::getKey).sorted().toList());
        }
        return new DecodedDocs(items, rawResourceNames, fixed, variable, automated, schematics(docs, knownRecipes),
                pumps, otherMachines(docs), buildRecipes);
    }

    /**
     * Bâtiments sans recette (extracteurs, générateurs, pompes de pipeline). Ces native classes ne sont pas requises :
     * absentes, elles ne chargent simplement rien ({@code bindAll} rend alors une liste vide).
     */
    private static List<DocsMachine> otherMachines(DocsFile docs) {
        List<DocsMachine> machines = new ArrayList<>();
        for (String nativeClass : CONSUMER_BUILDINGS) {
            machines.addAll(bindAll(docs, nativeClass, DocsMachine.class));
        }
        for (String nativeClass : GENERATOR_BUILDINGS) {
            bindAll(docs, nativeClass, DocsGenerator.class)
                    .forEach(g -> machines.add(new DocsMachine(g.className(), g.displayName(), "0.000000")));
        }
        return machines;
    }

    /** Noms affichés d'un fichier localisé (ex. fr.json), par {@code ClassName}. */
    static Map<String, String> localizedNames(DocsFile localized) {
        Map<String, String> names = new HashMap<>();
        for (String nativeClass : localized.nativeClasses()) {
            List<JsonNode> classes = localized.classes(nativeClass);
            for (int index = 0; index < classes.size(); index++) {
                Location at = new Location(localized, nativeClass, index, classes.get(index));
                DocsLocalizedName name = at.bind(DocsLocalizedName.class);
                if (name.displayName() != null && !name.displayName().isBlank()) {
                    JsonNode className = name.className();
                    if (className == null) {
                        throw at.fieldError("ClassName is missing: has the game data format changed?");
                    }
                    if (!className.isString()) {
                        throw at.fieldError("ClassName is not a string but " + className.getNodeType());
                    }
                    names.putIfAbsent(className.stringValue(), name.displayName());
                }
            }
        }
        return names;
    }

    private static void requireNativeClasses(DocsFile docs) {
        for (String nativeClass : REQUIRED_NATIVE_CLASSES) {
            if (docs.classes(nativeClass).isEmpty()) {
                throw new GameDataFormatException(docs.source() + ": Required native class " + nativeClass
                        + " is missing or empty: has the game data format changed?");
            }
        }
    }

    /**
     * Items réels : classes portant un {@code mForm} autre que {@code RF_INVALID}, dans l'ordre du fichier.
     * Ceux de {@code FGResourceDescriptor} sont ajoutés à {@code rawResourceNames} (E-05).
     */
    private static List<DocsItem> items(DocsFile docs, Set<String> rawResourceNames) {
        List<DocsItem> items = new ArrayList<>();
        for (String nativeClass : docs.nativeClasses()) {
            List<JsonNode> classes = docs.classes(nativeClass);
            for (int index = 0; index < classes.size(); index++) {
                JsonNode node = classes.get(index);
                if (!node.has("mForm")) {
                    continue; // pas un item
                }
                Location at = new Location(docs, nativeClass, index, node);
                JsonNode form = node.get("mForm");
                if (!form.isString()) {
                    throw at.fieldError("mForm is not a string but " + form.getNodeType());
                }
                if (!NON_ITEM_FORM.equals(form.stringValue())) { // bâtiments, véhicules… : seul mForm est lu
                    DocsItem item = at.bind(DocsItem.class);
                    items.add(item);
                    if (RAW_RESOURCES.equals(nativeClass)) {
                        rawResourceNames.add(item.className());
                    }
                }
            }
        }
        return items;
    }

    /**
     * Recettes produites dans une machine. {@code mProducedIn} est lu en premier : une recette uniquement manuelle
     * est écartée sans exiger le reste ; un bâtiment inconnu est une erreur (monde fermé, B-16).
     *
     * @param manualProducts rempli : pour chaque recette manuelle, les noms de ses produits (bâtiments compris),
     *                       pour retrouver la recette de construction de l'extracteur d'eau (E-18)
     */
    private static List<DecodedDocs.DecodedRecipe> automatedRecipes(DocsFile docs, Set<String> machineNames,
                                                                    Set<String> variableMachineNames,
                                                                    Set<String> allRecipeNames,
                                                                    Map<String, List<String>> manualProducts) {
        List<DecodedDocs.DecodedRecipe> recipes = new ArrayList<>();
        List<JsonNode> classes = docs.classes("FGRecipe");
        for (int index = 0; index < classes.size(); index++) {
            Location at = new Location(docs, "FGRecipe", index, classes.get(index));
            DocsRecipe.Header header = at.bind(DocsRecipe.Header.class);
            allRecipeNames.add(header.className()); // automatisée ou manuelle : cible de déblocage légitime
            List<String> buildings = at.parseField("mProducedIn", () -> UnrealStructParser.parseClassNames(header.producedIn()));
            List<String> unknown = buildings.stream()
                    .filter(b -> !machineNames.contains(b) && !NON_AUTOMATED_BUILDINGS.contains(b))
                    .toList();
            if (!unknown.isEmpty()) {
                throw at.error("is produced in unknown buildings " + unknown
                        + ": new machine type, or new manual workbench to declare?");
            }
            if (buildings.stream().anyMatch(machineNames::contains)) {
                DocsRecipe raw = at.bind(DocsRecipe.class);
                if (buildings.stream().anyMatch(variableMachineNames::contains)) {
                    // E-16 : sans ces champs, la puissance d'une machine variable serait inconnue (0 MW dans le jeu).
                    if (raw.variablePowerConstant() == null) {
                        throw at.fieldError("mVariablePowerConsumptionConstant is missing: has the game data format changed?");
                    }
                    if (raw.variablePowerFactor() == null) {
                        throw at.fieldError("mVariablePowerConsumptionFactor is missing: has the game data format changed?");
                    }
                }
                recipes.add(new DecodedDocs.DecodedRecipe(raw.className(), raw.displayName(),
                        at.parseField("mIngredients", () -> UnrealStructParser.parseItemAmounts(raw.ingredients())),
                        at.parseField("mProduct", () -> UnrealStructParser.parseItemAmounts(raw.product())),
                        buildings, raw.manufacturingDuration(), raw.variablePowerConstant(), raw.variablePowerFactor()));
            } else if (header.product() != null) {
                // Recette manuelle : seuls ses produits servent, pour trouver la construction de l'extracteur (E-18).
                manualProducts.put(header.className(), at.parseField("mProduct",
                        () -> UnrealStructParser.parseItemAmounts(header.product())).stream().map(RawItemAmount::className).toList());
            }
        }
        return recipes;
    }

    /** Extracteurs d'eau ; chacun ne doit pouvoir extraire que l'eau (E-19). */
    private static List<DocsWaterPump> waterPumps(DocsFile docs) {
        List<DocsWaterPump> pumps = new ArrayList<>();
        List<JsonNode> classes = docs.classes(WATER_PUMPS);
        if (classes.size() != 1) {
            // Une seule recette synthétique Synthetic_WaterExtraction_C : plusieurs extracteurs la dupliqueraient.
            throw new GameDataFormatException(docs.source() + ": " + WATER_PUMPS + " must contain exactly one class, got "
                    + classes.size());
        }
        for (int index = 0; index < classes.size(); index++) {
            Location at = new Location(docs, WATER_PUMPS, index, classes.get(index));
            DocsWaterPump pump = at.bind(DocsWaterPump.class);
            if (!"True".equals(pump.onlyAllowCertainResources())) {
                throw at.fieldError("mOnlyAllowCertainResources must be True, got " + pump.onlyAllowCertainResources());
            }
            List<String> allowed = at.parseField("mAllowedResources", () -> UnrealStructParser.parseClassNames(pump.allowedResources()));
            if (!allowed.equals(List.of(WATER))) {
                // Un patch qui rendrait l'extracteur multi-ressource doit se voir : la recette synthétique ne produit que l'eau.
                throw at.fieldError("mAllowedResources must be exactly [" + WATER + "], got " + allowed);
            }
            pumps.add(pump);
        }
        return pumps;
    }

    /** Convention du jeu : le bâtiment {@code Build_X_C} est construit par une recette qui produit {@code Desc_X_C}. */
    private static String buildingDescriptor(String buildingClassName) {
        if (!buildingClassName.startsWith("Build_")) {
            throw new GameDataFormatException(buildingClassName + " does not follow the Build_X_C naming convention");
        }
        return "Desc_" + buildingClassName.substring("Build_".length());
    }

    /**
     * @param knownRecipes recettes automatisées, manuelles et cosmétiques : seules cibles de déblocage admises (monde
     *                     fermé, T3), sans quoi un chemin de recette changé par un patch serait ignoré en silence
     */
    private static List<DecodedDocs.DecodedSchematic> schematics(DocsFile docs, Set<String> knownRecipes) {
        List<DecodedDocs.DecodedSchematic> schematics = new ArrayList<>();
        List<JsonNode> classes = docs.classes("FGSchematic");
        // Premier passage : un accord peut viser un schematic déclaré plus loin dans le fichier (T3b).
        List<Location> locations = new ArrayList<>();
        List<DocsSchematic> raws = new ArrayList<>();
        for (int index = 0; index < classes.size(); index++) {
            Location at = new Location(docs, "FGSchematic", index, classes.get(index));
            locations.add(at);
            raws.add(at.bind(DocsSchematic.class));
        }
        Set<String> knownSchematics = new HashSet<>();
        raws.forEach(r -> knownSchematics.add(r.className()));
        for (int index = 0; index < raws.size(); index++) {
            Location at = locations.get(index);
            DocsSchematic raw = raws.get(index);
            List<String> recipes = new ArrayList<>();
            List<String> granted = new ArrayList<>();
            for (int i = 0; i < raw.unlocks().size(); i++) {
                DocsUnlock unlock = raw.unlocks().get(i);
                String path = "mUnlocks[" + i + "]";
                if (RECIPE_UNLOCK_CLASSES.contains(unlock.unlockClass())) {
                    if (unlock.recipes() == null) {
                        throw at.fieldError(path + ".mRecipes is missing: has the game data format changed?");
                    }
                    List<String> targets = at.parseField(path + ".mRecipes", () -> UnrealStructParser.parseClassNames(unlock.recipes()));
                    List<String> unknown = targets.stream().filter(t -> !knownRecipes.contains(t)).toList();
                    if (!unknown.isEmpty()) {
                        throw at.fieldError(path + ".mRecipes targets unknown recipes " + unknown);
                    }
                    recipes.addAll(targets);
                } else if (SCHEMATIC_UNLOCK_CLASS.equals(unlock.unlockClass())) {
                    if (unlock.schematics() == null) {
                        throw at.fieldError(path + ".mSchematics is missing: has the game data format changed?");
                    }
                    List<String> targets = at.parseField(path + ".mSchematics", () -> UnrealStructParser.parseClassNames(unlock.schematics()));
                    List<String> unknown = targets.stream().filter(t -> !knownSchematics.contains(t)).toList();
                    if (!unknown.isEmpty()) {
                        throw at.fieldError(path + ".mSchematics targets unknown schematics " + unknown);
                    }
                    granted.addAll(targets);
                } else if (!OTHER_UNLOCK_CLASSES.contains(unlock.unlockClass())) {
                    throw at.fieldError(path + ".Class is not a known unlock class: " + unlock.unlockClass());
                }
            }
            if (!EVENT_LIST.matcher(raw.relevantEvents()).matches()) {
                throw at.fieldError("mRelevantEvents is not an event list such as (EV_Christmas): " + raw.relevantEvents());
            }
            if (!raw.techTier().matches("\\d{1,9}")) { // 9 chiffres : reste un int (réel : 0 à 9)
                throw at.fieldError("mTechTier is not a non-negative integer: " + raw.techTier());
            }
            SchematicType type = SCHEMATIC_TYPES.get(raw.type());
            if (type == null) {
                throw at.fieldError("mType is not a known schematic type: " + raw.type());
            }
            schematics.add(new DecodedDocs.DecodedSchematic(raw.className(), raw.displayName(), type, Integer.parseInt(raw.techTier()),
                    raw.relevantEvents(), recipes, granted));
        }
        return schematics;
    }

    private static <T> List<T> bindAll(DocsFile docs, String nativeClass, Class<T> type) {
        List<T> records = new ArrayList<>();
        List<JsonNode> classes = docs.classes(nativeClass);
        for (int index = 0; index < classes.size(); index++) {
            records.add(new Location(docs, nativeClass, index, classes.get(index)).bind(type));
        }
        return records;
    }

    private static ObjectMapper strictMapper() {
        // Un nombre ou un booléen là où le jeu écrit une chaîne est refusé : pas de coercition vers le texte.
        return JsonMapper.builder()
                .withCoercionConfig(LogicalType.Textual, config -> {
                    for (CoercionInputShape shape : List.of(CoercionInputShape.Integer, CoercionInputShape.Float,
                            CoercionInputShape.Boolean)) {
                        config.setCoercion(shape, CoercionAction.Fail);
                    }
                })
                .build();
    }

    /** Une classe du jeu dans son fichier : sert à décoder et à situer les erreurs. */
    private record Location(DocsFile docs, String nativeClass, int index, JsonNode node) {

        <T> T bind(Class<T> type) {
            rejectExplicitNulls(node, type, "");
            try {
                return MAPPER.treeToValue(node, type);
            } catch (DatabindException e) {
                throw fieldError(problem(e), e);
            } catch (Exception e) {
                throw new GameDataFormatException(prefix() + " cannot be decoded: " + e.getMessage(), e);
            }
        }

        /** Parse une chaîne Unreal d'un champ en situant son éventuelle erreur : {@code … Recipe_X_C.mProduct: …}. */
        <T> T parseField(String field, Supplier<T> parsing) {
            try {
                return parsing.get();
            } catch (GameDataFormatException e) {
                throw fieldError(field + ": " + e.getMessage(), e);
            }
        }

        /** Erreur qui ne porte pas sur un champ précis : {@code … Recipe_X_C is produced in …}. */
        GameDataFormatException error(String problem) {
            return new GameDataFormatException(prefix() + " " + problem);
        }

        /** Erreur sur un champ ; {@code fieldProblem} commence par le chemin du champ : {@code … Recipe_X_C.mProduct is missing}. */
        GameDataFormatException fieldError(String fieldProblem) {
            return new GameDataFormatException(prefix() + "." + fieldProblem);
        }

        GameDataFormatException fieldError(String fieldProblem, Throwable cause) {
            return new GameDataFormatException(prefix() + "." + fieldProblem, cause);
        }

        /**
         * Un {@code null} JSON sur un champ optionnel n'est pas une absence : c'est un changement de format. Les
         * champs optionnels se déduisent des annotations ({@code String} sans {@code required = true}), récursivement
         * dans les listes de records : une seule source de vérité, rien à tenir à jour à la main.
         */
        private void rejectExplicitNulls(JsonNode target, Class<?> type, String path) {
            if (target == null || !target.isObject() || !type.isRecord()) {
                return; // la forme de l'objet lui-même est contrôlée par le binding
            }
            for (RecordComponent component : type.getRecordComponents()) {
                JsonProperty property = component.getAccessor().getAnnotation(JsonProperty.class);
                JsonNode value = property == null ? null : target.get(property.value());
                if (value == null) {
                    continue;
                }
                if (component.getType() == String.class && !property.required() && value.isNull()) {
                    throw fieldError(path + property.value() + " is not a string but NULL");
                }
                if (value.isArray() && component.getGenericType() instanceof ParameterizedType list
                        && list.getActualTypeArguments()[0] instanceof Class<?> element) {
                    for (int i = 0; i < value.size(); i++) {
                        rejectExplicitNulls(value.get(i), element, path + property.value() + "[" + i + "].");
                    }
                }
            }
        }

        /** {@code fr.json: FGRecipe[12] Recipe_X_C} — ne lève jamais, pour ne pas masquer l'erreur rapportée. */
        private String prefix() {
            JsonNode className = node.get("ClassName");
            String name = className != null && className.isString() ? className.stringValue() : "<class without ClassName>";
            return docs.source() + ": " + nativeClass + "[" + index + "] " + name;
        }

        /** Traduit l'erreur Jackson en « champ manquant » ou « forme inattendue », avec le chemin du champ. */
        private String problem(DatabindException e) {
            StringBuilder where = new StringBuilder();
            JsonNode value = node;
            for (JacksonException.Reference ref : e.getPath()) {
                if (ref.getPropertyName() != null) {
                    where.append(where.isEmpty() ? "" : ".").append(ref.getPropertyName());
                    value = value == null ? null : value.get(ref.getPropertyName());
                } else {
                    where.append('[').append(ref.getIndex()).append(']');
                    value = value == null ? null : value.get(ref.getIndex());
                }
            }
            if (value == null) {
                return where + " is missing: has the game data format changed?";
            }
            Class<?> target = e instanceof MismatchedInputException m ? m.getTargetType() : null;
            if (target == null && value.isNull()) {
                return where + " must not be null";
            }
            return where + " is not " + expected(target, value) + " but " + value.getNodeType();
        }

        private static String expected(Class<?> target, JsonNode value) {
            if (target == null) {
                return "valid";
            }
            if (target == String.class) {
                return "a string";
            }
            if (Collection.class.isAssignableFrom(target)) {
                return "an array of objects";
            }
            return "an object";
        }
    }
}
