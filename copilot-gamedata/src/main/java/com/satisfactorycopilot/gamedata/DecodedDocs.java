package com.satisfactorycopilot.gamedata;

import com.satisfactorycopilot.domain.SchematicType;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Contenu d'un fichier de structure (en-US.json) une fois décodé et validé en forme par {@link DocsDecoder}.
 * Le mapping vers le domaine ({@link DocsCatalogLoader}) ne travaille que sur ces records (E-04). Les chaînes
 * Unreal y sont déjà parsées : leur format fait partie de la forme validée au décodage (S2-1).
 *
 * @param items            items réels ({@code RF_INVALID} déjà écartés), dans l'ordre du fichier
 * @param rawResourceNames {@code ClassName} des items venant de {@code FGResourceDescriptor} : ressources brutes (E-05)
 * @param fixedMachines    machines {@code FGBuildableManufacturer}
 * @param variableMachines machines {@code FGBuildableManufacturerVariablePower}
 * @param automatedRecipes recettes produites dans une machine (les recettes manuelles sont écartées)
 * @param schematics       tous les schematics
 * @param waterPumps       extracteurs d'eau ({@code FGBuildableWaterPump}) : machine fixe + recette synthétique (T5)
 * @param otherMachines    bâtiments sans recette chargés comme machines (extracteurs, générateurs, pompes de pipeline),
 *                         pour le tableau de bord des usines ; la puissance des générateurs vaut 0
 * @param buildRecipes     par extracteur, ses recettes de construction (produit = {@code Desc_X_C} pour {@code Build_X_C})
 */
record DecodedDocs(
        List<DocsItem> items,
        Set<String> rawResourceNames,
        List<DocsMachine> fixedMachines,
        List<DocsMachine> variableMachines,
        List<DecodedRecipe> automatedRecipes,
        List<DecodedSchematic> schematics,
        List<DocsWaterPump> waterPumps,
        List<DocsMachine> otherMachines,
        Map<String, List<String>> buildRecipes) {

    DecodedDocs {
        items = List.copyOf(items);
        rawResourceNames = Set.copyOf(rawResourceNames);
        fixedMachines = List.copyOf(fixedMachines);
        variableMachines = List.copyOf(variableMachines);
        automatedRecipes = List.copyOf(automatedRecipes);
        schematics = List.copyOf(schematics);
        waterPumps = List.copyOf(waterPumps);
        otherMachines = List.copyOf(otherMachines);
        buildRecipes = Map.copyOf(buildRecipes);
    }

    /** Recette automatisée, listes Unreal parsées (quantités encore brutes : fluides en litres). */
    record DecodedRecipe(
            String className,
            String displayName,
            List<RawItemAmount> ingredients,
            List<RawItemAmount> product,
            List<String> producedIn,
            String manufacturingDuration,
            String variablePowerConstant,
            String variablePowerFactor) {

        DecodedRecipe {
            ingredients = List.copyOf(ingredients);
            product = List.copyOf(product);
            producedIn = List.copyOf(producedIn);
        }
    }

    /**
     * Schematic : champs bruts du jeu, plus les recettes que ses déblocages listent (automatisées, manuelles ou
     * cosmétiques : le tri se fait au mapping).
     */
    record DecodedSchematic(String className, String displayName, SchematicType type, int techTier, String relevantEvents,
                            List<String> unlockedRecipes, List<String> grantedSchematics) {

        DecodedSchematic {
            unlockedRecipes = List.copyOf(unlockedRecipes);
            grantedSchematics = List.copyOf(grantedSchematics);
        }
    }
}
