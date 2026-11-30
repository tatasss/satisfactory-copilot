package com.satisfactorycopilot.gamedata;

import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.Item;
import com.satisfactorycopilot.domain.ItemAmount;
import com.satisfactorycopilot.domain.ItemForm;
import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.domain.Machine;
import com.satisfactorycopilot.domain.MachineId;
import com.satisfactorycopilot.domain.PowerRange;
import com.satisfactorycopilot.domain.Recipe;
import com.satisfactorycopilot.domain.RecipeId;
import com.satisfactorycopilot.domain.Schematic;
import com.satisfactorycopilot.domain.SchematicId;
import com.satisfactorycopilot.domain.SchematicType;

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
import java.util.stream.Stream;

/**
 * Traduit les Docs.json du jeu vers le {@link GameCatalog} du domaine.
 * <p>
 * Deux temps (S2-1) : {@link DocsDecoder} décode et valide la <em>forme</em> des classes du jeu ; ce mapper
 * travaille sur les records obtenus et applique les règles du jeu : fluides en litres, recette dans une seule
 * machine, recettes alternatives déclarées via les schematics.
 */
public final class DocsCatalogLoader {

    /** Préfixe de nom des recettes alternatives dans le jeu ; second signal de B-24b, indépendant des schematics. */
    static final String ALTERNATE_RECIPE_PREFIX = "Recipe_Alternate_";

    /** Recette synthétique d'extraction d'eau (E-18) : absente des fichiers du jeu. */
    static final RecipeId WATER_EXTRACTION = RecipeId.of("Synthetic_WaterExtraction_C");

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

    /** Décode puis mappe : point d'entrée commun de {@code load} et des tests sur JSON en mémoire. */
    static GameCatalog map(DocsFile docs, Optional<DocsFile> localized) {
        DecodedDocs decoded = DocsDecoder.decode(docs);
        return map(decoded, localized.map(DocsDecoder::localizedNames).orElse(Map.of()));
    }

    /**
     * Mapping pur vers le domaine, sur des records déjà valides en forme (E-04) : aucune validation des classes
     * natives requises ici, c'est le rôle de {@link DocsDecoder}.
     */
    static GameCatalog map(DecodedDocs docs, Map<String, String> localizedNames) {
        Map<ItemId, Item> items = items(docs.items(), docs.rawResourceNames(), localizedNames);
        requireSinkPointsWhenSolidsExist(items.values());
        List<Machine> machines = Stream.concat(
                        Stream.concat(docs.fixedMachines().stream(), docs.variableMachines().stream()).map(m -> machine(m, localizedNames)),
                        Stream.concat(docs.waterPumps().stream().map(p -> waterPump(p, localizedNames)),
                                docs.otherMachines().stream().map(m -> machine(m, localizedNames))))
                .toList();
        Map<MachineId, Machine> machinesById = machines.stream().collect(Collectors.toMap(Machine::id, m -> m,
                (first, second) -> { throw new GameDataFormatException("Machine declared twice: " + first.id()); }));
        Set<MachineId> variableMachines = docs.variableMachines().stream().map(m -> MachineId.of(m.className()))
                .collect(Collectors.toSet());
        Map<String, List<DecodedDocs.DecodedSchematic>> unlockers = unlockers(docs.schematics());

        List<Recipe> recipes = new ArrayList<>();
        for (DecodedDocs.DecodedRecipe recipe : docs.automatedRecipes()) {
            recipes.add(rejectedByDomain(recipe.className(), () -> toRecipe(recipe, items, machinesById, variableMachines, unlockers, localizedNames)));
        }
        List<Recipe> automated = requireNonEmpty(recipes, "automated recipe");
        requireAlternatesWhenDeclared(docs.schematics(), automated);
        requireEveryRecipeUnlocked(automated);
        Set<RecipeId> automatedIds = automated.stream().map(Recipe::id).collect(Collectors.toSet());
        Map<String, Set<SchematicId>> pumpUnlockers = new HashMap<>();
        docs.waterPumps().forEach(pump -> pumpUnlockers.put(pump.className(), extractorUnlockers(pump, docs)));
        Set<SchematicId> waterUnlockers = pumpUnlockers.values().stream().flatMap(Set::stream).collect(Collectors.toSet());
        Set<SchematicId> starting = startingSchematics(docs.schematics(), automatedIds);
        List<Schematic> schematics = docs.schematics().stream()
                .map(s -> schematic(s, automatedIds, waterUnlockers, starting, localizedNames)).toList();
        // Recettes synthétiques ajoutées APRÈS les gardes E-12, B-24, B-24b : elles ne viennent pas du jeu (E-18).
        List<Recipe> all = new ArrayList<>(automated);
        docs.waterPumps().forEach(pump -> all.add(rejectedByDomain(pump.className(),
                () -> waterExtraction(pump, items, machinesById.get(MachineId.of(pump.className())),
                        pumpUnlockers.get(pump.className())))));
        return rejectedByDomain("GameCatalog", () -> new GameCatalog(items.values(), machines, all, schematics));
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

    private static Map<ItemId, Item> items(List<DocsItem> decoded, Set<String> rawResources, Map<String, String> names) {
        Map<ItemId, Item> items = new LinkedHashMap<>();
        for (DocsItem raw : decoded) {
            ItemForm form = toForm(raw.form());
            int sinkPoints = sinkPoints(raw);
            // S2-2 : le jeu n'a pas de champ « sinkable » ; on l'infère (vérifié sur les 195 items réels).
            boolean sinkable = form == ItemForm.SOLID && sinkPoints > 0;
            Item item = rejectedByDomain(raw.className(), () -> new Item(ItemId.of(raw.className()),
                    name(raw.className(), raw.displayName(), names), form, sinkPoints,
                    rawResources.contains(raw.className()), sinkable));
            if (items.putIfAbsent(item.id(), item) != null) {
                throw new GameDataFormatException("Item declared twice: " + item.id());
            }
        }
        return items;
    }

    private static Machine machine(DocsMachine raw, Map<String, String> names) {
        return rejectedByDomain(raw.className(), () -> new Machine(MachineId.of(raw.className()),
                name(raw.className(), raw.displayName(), names),
                parseDouble(raw.className(), "mPowerConsumption", raw.powerConsumption())));
    }

    /**
     * Pour chaque recette débloquée, les schematics qui la débloquent (provenance, E-11). Lu pour <em>tous</em> les
     * schematics (B-28) : un format cassé doit se voir partout, et la progression (D-05) a besoin de tous les déblocages.
     */
    private static Map<String, List<DecodedDocs.DecodedSchematic>> unlockers(List<DecodedDocs.DecodedSchematic> schematics) {
        Map<String, List<DecodedDocs.DecodedSchematic>> unlockers = new HashMap<>();
        for (DecodedDocs.DecodedSchematic schematic : schematics) {
            schematic.unlockedRecipes().forEach(recipe -> unlockers.computeIfAbsent(recipe, k -> new ArrayList<>()).add(schematic));
        }
        return unlockers;
    }

    /** E-17 : l'extracteur d'eau devient une machine fixe. */
    private static Machine waterPump(DocsWaterPump raw, Map<String, String> names) {
        return rejectedByDomain(raw.className(), () -> new Machine(MachineId.of(raw.className()),
                name(raw.className(), raw.displayName(), names),
                parseDouble(raw.className(), "mPowerConsumption", raw.powerConsumption())));
    }

    /**
     * E-18 : recette synthétique d'extraction d'eau. L'extracteur produit {@code mItemsPerCycle} (litres, donc / 1000
     * en m³) toutes les {@code mExtractCycleTime} secondes, sans ingrédient, à la puissance de la machine.
     */
    private static Recipe waterExtraction(DocsWaterPump pump, Map<ItemId, Item> items, Machine machine,
                                          Set<SchematicId> unlockedBy) {
        Item water = items.get(ItemId.of(DocsDecoder.WATER));
        if (water == null) {
            throw new GameDataFormatException(pump.className() + " extracts " + DocsDecoder.WATER + ", which is not an item");
        }
        double liters = parseDouble(pump.className(), "mItemsPerCycle", pump.itemsPerCycle());
        double quantity = water.form().isFluid() ? liters / LITERS_PER_CUBIC_METER : liters;
        return new Recipe(WATER_EXTRACTION, machine.name(), machine.id(),
                parseDouble(pump.className(), "mExtractCycleTime", pump.extractCycleTime()),
                List.of(), List.of(new ItemAmount(water.id(), quantity)),
                false, unlockedBy, new PowerRange(machine.powerMW(), machine.powerMW()), true);
    }

    /**
     * E-18 révisé : la provenance de l'eau synthétique est celle de l'extracteur, c'est-à-dire les schematics qui
     * débloquent sa recette de construction (réel : Schematic_3-1_C).
     */
    private static Set<SchematicId> extractorUnlockers(DocsWaterPump pump, DecodedDocs docs) {
        List<String> buildRecipes = docs.buildRecipes().getOrDefault(pump.className(), List.of());
        // Garde : sans provenance, l'eau synthétique serait inatteignable en silence pour la progression (D-05).
        if (buildRecipes.isEmpty()) {
            throw new GameDataFormatException(pump.className() + " has no build recipe: no recipe produces its building descriptor");
        }
        if (buildRecipes.size() > 1) {
            throw new GameDataFormatException(pump.className() + " has several build recipes " + buildRecipes);
        }
        Set<SchematicId> unlockers = docs.schematics().stream()
                .filter(s -> s.unlockedRecipes().contains(buildRecipes.getFirst()))
                .map(s -> SchematicId.of(s.className()))
                .collect(Collectors.toSet());
        if (unlockers.isEmpty()) {
            throw new GameDataFormatException(pump.className() + " build recipe " + buildRecipes.getFirst()
                    + " is unlocked by no schematic");
        }
        return unlockers;
    }

    /**
     * Schematic de démarrage (acquis d'office) : un {@code EST_Custom} hors événement, qu'aucun schematic n'accorde, et
     * qui débloque au moins une recette automatisée. Réel (2026-11-21) : {@code Schematic_StartingRecipes_C} seul ; les
     * autres CUSTOM non accordés (boutique AWESOME, contenus partenaires, FICSMAS non marqués) n'ont aucune recette
     * automatisée. Garde « au plus un » : un second candidat signale un changement de format.
     */
    private static Set<SchematicId> startingSchematics(List<DecodedDocs.DecodedSchematic> schematics,
                                                       Set<RecipeId> automated) {
        Set<String> granted = schematics.stream().flatMap(s -> s.grantedSchematics().stream()).collect(Collectors.toSet());
        List<String> candidates = schematics.stream()
                .filter(s -> s.type() == SchematicType.CUSTOM && s.relevantEvents().isBlank())
                .filter(s -> !granted.contains(s.className()))
                .filter(s -> s.unlockedRecipes().stream().map(RecipeId::of).anyMatch(automated::contains))
                .map(DecodedDocs.DecodedSchematic::className).toList();
        if (candidates.size() > 1) {
            throw new GameDataFormatException("Several starting schematics (ungranted, non-event EST_Custom unlocking"
                    + " automated recipes), the game has only one: " + candidates);
        }
        return candidates.stream().map(SchematicId::of).collect(Collectors.toSet());
    }

    /** Les recettes manuelles et cosmétiques débloquées ne sont pas au catalogue : seules les automatisées sont reprises. */
    private static Schematic schematic(DecodedDocs.DecodedSchematic raw, Set<RecipeId> automated,
                                       Set<SchematicId> waterUnlockers, Set<SchematicId> starting,
                                       Map<String, String> names) {
        Set<RecipeId> unlocked = raw.unlockedRecipes().stream().map(RecipeId::of).filter(automated::contains)
                .collect(Collectors.toCollection(HashSet::new));
        if (waterUnlockers.contains(SchematicId.of(raw.className()))) {
            unlocked.add(WATER_EXTRACTION); // les deux côtés de la provenance (GameCatalog.checkProvenance)
        }
        return rejectedByDomain(raw.className(), () -> new Schematic(SchematicId.of(raw.className()),
                name(raw.className(), raw.displayName(), names), raw.type(),
                raw.techTier(), unlocked,
                raw.grantedSchematics().stream().map(SchematicId::of).collect(Collectors.toSet()),
                !raw.relevantEvents().isBlank(), starting.contains(SchematicId.of(raw.className()))));
    }

    private static Recipe toRecipe(DecodedDocs.DecodedRecipe raw, Map<ItemId, Item> items, Map<MachineId, Machine> machinesById,
                                   Set<MachineId> variableMachines,
                                   Map<String, List<DecodedDocs.DecodedSchematic>> unlockers, Map<String, String> names) {
        String className = raw.className();
        List<DecodedDocs.DecodedSchematic> by = unlockers.getOrDefault(className, List.of());
        // Les bâtiments inconnus et les recettes manuelles ont déjà été écartés au décodage (B-16).
        List<MachineId> producedIn = raw.producedIn().stream()
                .map(MachineId::of)
                .filter(machinesById::containsKey)
                .distinct()
                .toList();
        if (producedIn.size() > 1) {
            throw new GameDataFormatException(className + " is produced in several machines: " + producedIn);
        }
        return new Recipe(
                RecipeId.of(className),
                name(className, raw.displayName(), names),
                producedIn.getFirst(),
                parseDouble(className, "mManufactoringDuration", raw.manufacturingDuration()),
                amounts(raw.ingredients(), items, className),
                amounts(raw.product(), items, className),
                // Alternative = débloquée par un disque dur (S2-3), et la provenance complète est conservée.
                by.stream().anyMatch(sch -> sch.type() == SchematicType.ALTERNATE),
                by.stream().map(sch -> SchematicId.of(sch.className())).collect(Collectors.toSet()),
                power(raw, machinesById.get(producedIn.getFirst()), variableMachines),
                false);
    }

    /**
     * Puissance de la recette (D-10). Machine fixe : sa puissance, les champs variables de la recette étant ignorés
     * (E-15). Machine variable : [constant, constant + factor] ; la moyenne en jeu est constant + factor / 2 (E-16).
     */
    private static PowerRange power(DecodedDocs.DecodedRecipe raw, Machine machine, Set<MachineId> variableMachines) {
        if (!variableMachines.contains(machine.id())) {
            return new PowerRange(machine.powerMW(), machine.powerMW());
        }
        double constant = parseDouble(raw.className(), "mVariablePowerConsumptionConstant", raw.variablePowerConstant());
        double factor = parseDouble(raw.className(), "mVariablePowerConsumptionFactor", raw.variablePowerFactor());
        return new PowerRange(constant, constant + factor);
    }

    private static List<ItemAmount> amounts(List<RawItemAmount> raw, Map<ItemId, Item> items, String recipe) {
        return raw.stream()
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

    static ItemForm toForm(String raw) {
        return switch (raw) {
            case "RF_SOLID" -> ItemForm.SOLID;
            case "RF_LIQUID" -> ItemForm.LIQUID;
            case "RF_GAS" -> ItemForm.GAS;
            default -> throw new GameDataFormatException("Unknown item form: " + raw);
        };
    }

    /**
     * Nom affiché : localisé s'il existe, sinon anglais. Le nom anglais est requis au décodage même quand une
     * traduction existe : c'est le repli, et son absence signalerait un changement de format.
     */
    private static String name(String className, String englishName, Map<String, String> localizedNames) {
        return localizedNames.getOrDefault(className, englishName);
    }

    /** Absent : 0 (4 items réels). Présent mais non entier : erreur de format. */
    private static int sinkPoints(DocsItem raw) {
        if (raw.sinkPoints() == null) {
            return 0;
        }
        try {
            return Integer.parseInt(raw.sinkPoints());
        } catch (NumberFormatException e) {
            throw new GameDataFormatException(raw.className() + ".mResourceSinkPoints is not an integer: " + raw.sinkPoints(), e);
        }
    }

    private static double parseDouble(String className, String field, String raw) {
        if (raw == null) {
            // Le décodeur l'exclut ; un DecodedDocs construit à la main ne doit pas donner une NPE anonyme.
            throw new GameDataFormatException(className + "." + field + " is missing");
        }
        try {
            return Double.parseDouble(raw);
        } catch (NumberFormatException e) {
            throw new GameDataFormatException(className + "." + field + " is not a number: " + raw, e);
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
     * Une perte <em>partielle</em> des alternatives n'est pas détectée ici (invariant de déblocage : étape 2, T3).
     */
    private static void requireAlternatesWhenDeclared(List<DecodedDocs.DecodedSchematic> schematics, List<Recipe> recipes) {
        if (recipes.stream().anyMatch(Recipe::alternate)) {
            return;
        }
        if (schematics.stream().anyMatch(s -> s.type() == SchematicType.ALTERNATE)) {
            throw new GameDataFormatException("EST_Alternate schematics exist but no automated recipe is alternate: "
                    + "has the unlock format (mUnlocks / mRecipes) changed?");
        }
        if (recipes.stream().anyMatch(r -> r.id().value().startsWith(ALTERNATE_RECIPE_PREFIX))) {
            throw new GameDataFormatException("Automated " + ALTERNATE_RECIPE_PREFIX + "* recipes exist but none is "
                    + "alternate: has the alternate schematic type (EST_Alternate) been renamed?");
        }
    }

    /**
     * Garde globale (T2) : {@code mResourceSinkPoints} est optionnel (absent sur 4 items réels), donc un renommage
     * du champ passerait inaperçu et rendrait {@code sinkable} faux partout. Des solides sans aucun point en est
     * le symptôme ; un catalogue sans solide ne dit rien.
     */
    private static void requireSinkPointsWhenSolidsExist(Collection<Item> items) {
        boolean solids = items.stream().anyMatch(i -> i.form() == ItemForm.SOLID);
        if (solids && items.stream().noneMatch(i -> i.form() == ItemForm.SOLID && i.sinkPoints() > 0)) {
            throw new GameDataFormatException("Solid items exist but none has sink points: "
                    + "has mResourceSinkPoints been renamed?");
        }
    }

    /**
     * Invariant de déblocage (E-12) : toute recette automatisée lue du jeu est débloquée par au moins un schematic
     * (vrai pour les 291 recettes réelles). Détecte une perte <em>partielle</em> des déblocages, que les gardes
     * globales B-24/B-24b ne voient pas.
     */
    private static void requireEveryRecipeUnlocked(List<Recipe> recipes) {
        List<RecipeId> orphans = recipes.stream().filter(r -> r.unlockedBy().isEmpty()).map(Recipe::id).toList();
        if (!orphans.isEmpty()) {
            throw new GameDataFormatException("Automated recipes unlocked by no schematic: " + orphans
                    + ": has the unlock format changed?");
        }
    }

    /** Un renommage de native class ou de champ par un patch viderait silencieusement le catalogue. */
    private static <T extends Collection<?>> T requireNonEmpty(T values, String kind) {
        if (values.isEmpty()) {
            throw new GameDataFormatException("No " + kind + " found: has the game data format changed?");
        }
        return values;
    }
}
