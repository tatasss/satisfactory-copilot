package com.satisfactorycopilot.gamedata;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.cfg.CoercionAction;
import com.fasterxml.jackson.databind.cfg.CoercionInputShape;
import com.fasterxml.jackson.databind.exc.MismatchedInputException;
import com.fasterxml.jackson.databind.type.LogicalType;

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

    /**
     * Classes natives dont l'absence (renommage par un patch) rendrait le catalogue silencieusement incomplet.
     * Une garde globale ne suffit pas : perdre une seule de ces classes laisserait un catalogue non vide (B-15).
     */
    static final List<String> REQUIRED_NATIVE_CLASSES = List.of(
            "FGRecipe", "FGSchematic", "FGItemDescriptor", RAW_RESOURCES, FIXED_MACHINES, VARIABLE_MACHINES);

    /**
     * Bâtiments non automatisés pouvant figurer dans {@code mProducedIn} (établis, build gun), relevés sur les
     * données réelles du 2026-11-21. Liste fermée : tout autre nom qui n'est pas une machine est une erreur (B-16).
     */
    static final Set<String> NON_AUTOMATED_BUILDINGS = Set.of(
            "BP_BuildGun_C", "FGBuildGun",
            "BP_WorkBenchComponent_C", "BP_WorkshopComponent_C",
            "FGBuildableAutomatedWorkBench", "Build_AutomatedWorkBench_C");

    private static final String NON_ITEM_FORM = "RF_INVALID";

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
        return new DecodedDocs(items, rawResourceNames, fixed, variable, automatedRecipes(docs, machineNames), schematics(docs));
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
                    if (!className.isTextual()) {
                        throw at.fieldError("ClassName is not a string but " + className.getNodeType());
                    }
                    names.putIfAbsent(className.textValue(), name.displayName());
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
                if (!form.isTextual()) {
                    throw at.fieldError("mForm is not a string but " + form.getNodeType());
                }
                if (!NON_ITEM_FORM.equals(form.textValue())) { // bâtiments, véhicules… : seul mForm est lu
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
     */
    private static List<DecodedDocs.DecodedRecipe> automatedRecipes(DocsFile docs, Set<String> machineNames) {
        List<DecodedDocs.DecodedRecipe> recipes = new ArrayList<>();
        List<JsonNode> classes = docs.classes("FGRecipe");
        for (int index = 0; index < classes.size(); index++) {
            Location at = new Location(docs, "FGRecipe", index, classes.get(index));
            DocsRecipe.Header header = at.bind(DocsRecipe.Header.class);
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
                recipes.add(new DecodedDocs.DecodedRecipe(raw.className(), raw.displayName(),
                        at.parseField("mIngredients", () -> UnrealStructParser.parseItemAmounts(raw.ingredients())),
                        at.parseField("mProduct", () -> UnrealStructParser.parseItemAmounts(raw.product())),
                        buildings, raw.manufacturingDuration()));
            }
        }
        return recipes;
    }

    private static List<DecodedDocs.DecodedSchematic> schematics(DocsFile docs) {
        List<DecodedDocs.DecodedSchematic> schematics = new ArrayList<>();
        List<JsonNode> classes = docs.classes("FGSchematic");
        for (int index = 0; index < classes.size(); index++) {
            Location at = new Location(docs, "FGSchematic", index, classes.get(index));
            DocsSchematic raw = at.bind(DocsSchematic.class);
            List<String> recipes = new ArrayList<>();
            for (int i = 0; i < raw.unlocks().size(); i++) {
                String unlockRecipes = raw.unlocks().get(i).recipes();
                recipes.addAll(at.parseField("mUnlocks[" + i + "].mRecipes",
                        () -> UnrealStructParser.parseClassNames(unlockRecipes == null ? "" : unlockRecipes)));
            }
            schematics.add(new DecodedDocs.DecodedSchematic(raw.type(), recipes));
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
        ObjectMapper mapper = new ObjectMapper();
        for (CoercionInputShape shape : List.of(CoercionInputShape.Integer, CoercionInputShape.Float, CoercionInputShape.Boolean)) {
            mapper.coercionConfigFor(LogicalType.Textual).setCoercion(shape, CoercionAction.Fail);
        }
        return mapper;
    }

    /** Une classe du jeu dans son fichier : sert à décoder et à situer les erreurs. */
    private record Location(DocsFile docs, String nativeClass, int index, JsonNode node) {

        <T> T bind(Class<T> type) {
            rejectExplicitNulls(node, type, "");
            try {
                return MAPPER.treeToValue(node, type);
            } catch (JsonMappingException e) {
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
            String name = className != null && className.isTextual() ? className.textValue() : "<class without ClassName>";
            return docs.source() + ": " + nativeClass + "[" + index + "] " + name;
        }

        /** Traduit l'erreur Jackson en « champ manquant » ou « forme inattendue », avec le chemin du champ. */
        private String problem(JsonMappingException e) {
            StringBuilder where = new StringBuilder();
            JsonNode value = node;
            for (JsonMappingException.Reference ref : e.getPath()) {
                if (ref.getFieldName() != null) {
                    where.append(where.isEmpty() ? "" : ".").append(ref.getFieldName());
                    value = value == null ? null : value.get(ref.getFieldName());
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
