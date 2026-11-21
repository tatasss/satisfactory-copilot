package com.satisfactorycopilot.gamedata;

import com.satisfactorycopilot.domain.GameCatalog;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Construit des Docs.json minimaux en mémoire pour les tests de robustesse. */
final class Docs {

    private Docs() {
    }

    /** Classes natives qu'un test peut omettre : un substitut neutre est ajouté s'il manque (B-15). */
    static final Map<String, String> PLACEHOLDERS = placeholders();

    /** Charge les groupes donnés, complétés des classes natives requises absentes. */
    static GameCatalog load(String... groups) {
        return loadExactly(withRequired(groups));
    }

    /** Charge exactement les groupes donnés, sans substitut. */
    static GameCatalog loadExactly(String... groups) {
        return DocsCatalogLoader.map(DocsFile.parse(json(groups)), Optional.empty());
    }

    static String[] withRequired(String... groups) {
        List<String> all = new ArrayList<>(List.of(groups));
        PLACEHOLDERS.forEach((nativeClass, placeholder) -> {
            if (all.stream().noneMatch(g -> g.contains("FactoryGame." + nativeClass + "'"))) {
                // Le schematic de substitution débloque les recettes fournies : invariant de déblocage (E-12).
                all.add(nativeClass.equals("FGSchematic") ? unlockingSchematic(all) : placeholder);
            }
        });
        // T5 : l'extracteur d'eau est requis ; sa recette d'extraction synthétique exige l'eau, la recette de construction
        // de l'extracteur et un schematic qui la débloque. Ajoutés en fin de liste, APRÈS les substituts : sinon le
        // schematic de l'extracteur passerait pour le schematic fourni par le test, et le substitut qui débloque les
        // recettes du test ne serait plus ajouté.
        if (all.stream().noneMatch(g -> g.contains("\"ClassName\":\"Desc_Water_C\""))) {
            all.add(group("FGResourceDescriptor", item("Desc_Water_C", "RF_LIQUID")));
        }
        if (all.stream().noneMatch(g -> g.contains("FactoryGame.FGBuildableWaterPump'"))) {
            all.add(group("FGBuildableWaterPump", waterPump()));
            all.add(group("FGRecipe", recipe("Recipe_WaterPump_C", "", amounts("Desc_WaterPump_C", "1"), "BP_BuildGun_C")));
            all.add(group("FGSchematic", schematic("Schematic_PlaceholderPump_C", "EST_Milestone", recipeUnlock("Recipe_WaterPump_C"))));
        }
        return all.toArray(String[]::new);
    }

    /** Schematic de substitution qui débloque toutes les recettes des groupes {@code FGRecipe} donnés. */
    private static String unlockingSchematic(List<String> groups) {
        String[] recipes = groups.stream()
                .filter(g -> g.contains("FactoryGame.FGRecipe'"))
                .flatMap(g -> RECIPE_NAME.matcher(g).results().map(m -> m.group(1)))
                .toArray(String[]::new);
        return group("FGSchematic", recipes.length == 0
                ? schematic("Schematic_Placeholder_C", "EST_Milestone")
                : schematic("Schematic_Placeholder_C", "EST_Milestone", recipeUnlock(recipes)));
    }

    private static final Pattern RECIPE_NAME = Pattern.compile("\\{\"ClassName\":\"([^\"]+)\"");

    private static Map<String, String> placeholders() {
        Map<String, String> placeholders = new LinkedHashMap<>();
        placeholders.put("FGResourceDescriptor", group("FGResourceDescriptor", item("Desc_PlaceholderOre_C", "RF_SOLID")));
        placeholders.put("FGBuildableManufacturerVariablePower",
                group("FGBuildableManufacturerVariablePower", machine("Build_PlaceholderVariable_C")));
        placeholders.put("FGSchematic", group("FGSchematic", schematic("Schematic_Placeholder_C", "EST_Milestone")));
        placeholders.put("FGCustomizationRecipe", group("FGCustomizationRecipe", "{\"ClassName\":\"Recipe_Placeholder_Paint_C\"}"));
        // Recette fabriquée au build gun uniquement : ignorée par le loader, n'ajoute rien au catalogue.
        placeholders.put("FGRecipe", group("FGRecipe",
                recipe("Recipe_Placeholder_C", "", "", "BP_BuildGun_C")));
        return Collections.unmodifiableMap(placeholders); // ordre stable, contrairement à Map.copyOf
    }

    /** Toutes les classes natives requises, sans substitut : base des tests B-15. */
    static String[] complete() {
        return withRequired(minimal());
    }

    static byte[] json(String... groups) {
        return ("[" + String.join(",", groups) + "]").getBytes(StandardCharsets.UTF_8);
    }

    static String group(String nativeClass, String... classes) {
        return "{\"NativeClass\":\"/Script/CoreUObject.Class'/Script/FactoryGame." + nativeClass + "'\","
                + "\"Classes\":[" + String.join(",", classes) + "]}";
    }

    static String item(String className, String form) {
        return "{\"ClassName\":\"" + className + "\",\"mDisplayName\":\"" + className + "\","
                + "\"mForm\":\"" + form + "\",\"mResourceSinkPoints\":\"1\"}";
    }

    static String machine(String className) {
        return "{\"ClassName\":\"" + className + "\",\"mDisplayName\":\"" + className + "\","
                + "\"mPowerConsumption\":\"4.000000\"}";
    }

    /** {@code producedIn} : noms de classe, ex. "Build_M_C". */
    static String recipe(String className, String ingredients, String products, String... producedIn) {
        String machines = Arrays.stream(producedIn)
                .map(m -> "\\\"/Game/Buildable/" + m + "." + m + "\\\"")
                .collect(Collectors.joining(",", "(", ")"));
        return "{\"ClassName\":\"" + className + "\",\"mDisplayName\":\"" + className + "\","
                + "\"mIngredients\":\"" + ingredients + "\",\"mProduct\":\"" + products + "\","
                + "\"mManufactoringDuration\":\"2.000000\",\"mProducedIn\":\"" + machines + "\"}";
    }

    /** Liste au format Unreal, déjà échappée pour JSON : {@code amounts("Desc_A_C", "1", "Desc_B_C", "2")}. */
    static String amounts(String... classAndAmount) {
        StringBuilder sb = new StringBuilder("(");
        for (int i = 0; i < classAndAmount.length; i += 2) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append("(ItemClass=\\\"/Game/Resource/").append(classAndAmount[i]).append('.')
                    .append(classAndAmount[i]).append("'\\\",Amount=").append(classAndAmount[i + 1]).append(')');
        }
        return sb.append(')').toString();
    }

    /**
     * Schematic complet (tous les champs requis) ; {@code unlocks} sont des objets JSON d'entrées de déblocage,
     * ex. {@link #recipeUnlock}.
     */
    static String schematic(String className, String type, String... unlocks) {
        return "{\"ClassName\":\"" + className + "\",\"mDisplayName\":\"" + className + "\",\"mType\":\"" + type + "\","
                + "\"mTechTier\":\"1\",\"mRelevantEvents\":\"\",\"mUnlocks\":[" + String.join(",", unlocks) + "]}";
    }

    /** Entrée {@code BP_UnlockRecipe_C} débloquant les recettes nommées (ex. "Recipe_B_C"). */
    static String recipeUnlock(String... recipeClassNames) {
        String recipes = Arrays.stream(recipeClassNames)
                .map(r -> "\\\"/Game/Recipes/" + r.substring(0, r.length() - 2) + "." + r + "'\\\"")
                .collect(Collectors.joining(",", "(", ")"));
        return "{\"Class\":\"BP_UnlockRecipe_C\",\"mRecipes\":\"" + recipes + "\"}";
    }

    /** Entrée {@code BP_UnlockSchematic_C} accordant les schematics nommés (ex. "Schematic_B_C"). */
    static String schematicUnlock(String... schematicClassNames) {
        String schematics = Arrays.stream(schematicClassNames)
                .map(n -> "\\\"/Game/Schematics/" + n.substring(0, n.length() - 2) + "." + n + "'\\\"")
                .collect(Collectors.joining(",", "(", ")"));
        return "{\"Class\":\"BP_UnlockSchematic_C\",\"mSchematics\":\"" + schematics + "\"}";
    }

    /** Extracteur d'eau tel que le jeu le décrit (relevé réel : 20 MW, 2000 L par cycle de 1 s). */
    static String waterPump() {
        return "{\"ClassName\":\"Build_WaterPump_C\",\"mDisplayName\":\"Water Extractor\",\"mPowerConsumption\":\"20.000000\","
                + "\"mExtractCycleTime\":\"1.000000\",\"mItemsPerCycle\":\"2000\",\"mOnlyAllowCertainResources\":\"True\","
                + "\"mAllowedResources\":\"(\\\"/Game/Resource/Desc_Water.Desc_Water_C'\\\")\"}";
    }

    /** Catalogue minimal valide : deux items solides, une machine, une recette A → B. */
    static String[] minimal() {
        return new String[]{
                group("FGItemDescriptor", item("Desc_A_C", "RF_SOLID"), item("Desc_B_C", "RF_SOLID")),
                group("FGBuildableManufacturer", machine("Build_M_C")),
                group("FGRecipe", recipe("Recipe_B_C", amounts("Desc_A_C", "1"), amounts("Desc_B_C", "1"), "Build_M_C"))
        };
    }
}
