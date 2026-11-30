package com.satisfactorycopilot.application.factory;

import com.satisfactorycopilot.application.catalog.NameOrder;
import com.satisfactorycopilot.application.factory.FactoryReport.Cause;
import com.satisfactorycopilot.application.factory.FactoryReport.IdCount;
import com.satisfactorycopilot.application.factory.FactoryReport.UnderusedGroup;
import com.satisfactorycopilot.application.factory.FactoryReport.UnderusedMachine;
import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.Item;
import com.satisfactorycopilot.domain.ItemAmount;
import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.domain.ItemRate;
import com.satisfactorycopilot.domain.Machine;
import com.satisfactorycopilot.domain.MachineId;
import com.satisfactorycopilot.domain.PowerRange;
import com.satisfactorycopilot.domain.Rate;
import com.satisfactorycopilot.domain.Recipe;
import com.satisfactorycopilot.domain.RecipeId;
import com.satisfactorycopilot.domain.Schematic;
import com.satisfactorycopilot.domain.SchematicId;
import com.satisfactorycopilot.domain.SchematicType;
import com.satisfactorycopilot.solver.RecipeUsage;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Un calcul du tableau (D-115 à D-124) : parcourt les machines du relevé une fois, accumule les trois blocs, puis
 * assemble et trie le {@link FactoryReport}. Un objet par appel : les accumulateurs sont modifiables.
 */
final class ReportComputation {

    private final GameCatalog catalog;
    private final Locale locale;
    private final FactorySnapshot snapshot;
    /** Recette synthétique d'extraction par machine : celle de l'eau (D-09), seul extracteur à débit connu (D-117). */
    private final Map<MachineId, Recipe> extractionRecipes;

    // Bloc 1
    private final Map<ItemId, Flow> flows = new LinkedHashMap<>();
    // Bloc 2 et extracteurs
    private final Map<GroupKey, Group> groups = new LinkedHashMap<>();
    private final Map<ExtractorKey, int[]> extractors = new LinkedHashMap<>();
    // Non mesurées et ignorés
    private final Map<String, Integer> unmeasuredRecipes = new LinkedHashMap<>();
    private final Map<String, Integer> unmeasuredMachines = new LinkedHashMap<>();
    private final Map<String, Integer> unknownRecipes = new LinkedHashMap<>();
    private final Map<String, Integer> unknownMachines = new LinkedHashMap<>();
    private final Map<String, Integer> noRecipe = new LinkedHashMap<>();
    // Bloc 3
    private final Map<String, Consumed> consumptionByMachine = new LinkedHashMap<>();
    private final Map<String, Produced> productionByMachine = new LinkedHashMap<>();
    private double consumedMin;
    private double consumedMax;
    private double clockedMin;
    private double clockedMax;
    private double unmeasuredClockedMin;
    private double unmeasuredClockedMax;
    private double produced;
    private double capacity;
    private double unmeasuredCapacity;

    ReportComputation(GameCatalog catalog, Locale locale, FactorySnapshot snapshot) {
        this.catalog = catalog;
        this.locale = locale;
        this.snapshot = snapshot;
        this.extractionRecipes = catalog.recipes().stream().filter(Recipe::synthetic)
                .collect(Collectors.toMap(Recipe::machine, r -> r, (first, second) -> first));
    }

    FactoryReport run() {
        for (SnapshotMachine machine : snapshot.machines()) {
            MachineKind kind = MachineKind.valueOf(machine.kind());
            Optional<Machine> known = catalog.machine(MachineId.of(machine.machineId()));
            // Un générateur inconnu du catalogue (réel : le brûleur du HUB) compte quand même, par id et sans nom : sa
            // capacité vient du relevé, pas du catalogue.
            if (known.isEmpty() && kind != MachineKind.GENERATION) {
                tally(unknownMachines, machine.machineId());
                continue;
            }
            switch (kind) {
                case PRODUCTION -> production(machine);
                case EXTRACTION -> extraction(machine, known.orElseThrow());
                case GENERATION -> generation(machine);
                case CONSUMER -> consumer(machine);
            }
        }
        Schematics schematics = schematics();
        return new FactoryReport(balance(), underused(), extractors(), power(),
                new FactoryReport.Unmeasured(counts(unmeasuredRecipes, this::recipeName),
                        counts(unmeasuredMachines, this::machineName)),
                progress(schematics),
                new FactoryReport.Ignored(counts(unknownRecipes, id -> null), counts(unknownMachines, id -> null),
                        schematics.unknown, counts(noRecipe, this::machineName)));
    }

    // --- Parcours des machines

    private void production(SnapshotMachine machine) {
        if (machine.recipeId() == null || machine.recipeId().isBlank()) {
            tally(noRecipe, machine.machineId());
            return;
        }
        // La recette fait foi, même faite ailleurs que sur la machine nommée : sa puissance est celle de la recette.
        Optional<Recipe> found = catalog.recipe(RecipeId.of(machine.recipeId()));
        if (found.isEmpty()) {
            tally(unknownRecipes, machine.recipeId());
            return;
        }
        Recipe recipe = found.get();
        PowerRange clocked = clockedPower(recipe.power(), machine.clock());
        Double productivity = machine.productivity();
        if (productivity == null) {
            tally(unmeasuredRecipes, machine.recipeId());
            unmeasuredClockedMin += clocked.minMW();
            unmeasuredClockedMax += clocked.maxMW();
            return;
        }
        double factor = machine.clock() * productivity;
        for (ItemRate rate : recipe.productRates()) {
            flow(rate.item()).produced += rate.rate().perMinute() * factor;
        }
        for (ItemRate rate : recipe.ingredientRates()) {
            flow(rate.item()).consumed += rate.rate().perMinute() * factor;
        }
        consume(machine.machineId(), clocked, productivity);
        if (productivity < FactoryReportUseCase.UNDERUSE_THRESHOLD) {
            Group group = groups.computeIfAbsent(new GroupKey(recipe.id().value(), recipe.machine().value(), null),
                    key -> new Group(key, recipe.name(), recipe.products().getFirst().item().value(), true));
            group.lost += recipe.productRates().getFirst().rate().perMinute() * machine.clock() * (1 - productivity);
            String missing = missingItem(machine, recipe);
            group.machines.add(new UnderusedMachine(productivity, machine.clock(), machine.position(),
                    missing == null ? Cause.OUTPUT_BLOCKED : Cause.INPUT_MISSING, missing));
        }
    }

    private void extraction(SnapshotMachine machine, Machine extractor) {
        String resource = machine.resourceItemId() == null || machine.resourceItemId().isBlank()
                ? null : machine.resourceItemId();
        Recipe recipe = extractionRecipes.get(extractor.id());
        int[] counts = extractors.computeIfAbsent(new ExtractorKey(machine.machineId(), resource), key -> new int[2]);
        counts[0]++;
        if (recipe == null && resource != null && catalog.item(ItemId.of(resource)).isPresent()) {
            flow(ItemId.of(resource)).productionUnknown = true;
        }
        PowerRange clocked = clockedPower(new PowerRange(extractor.powerMW(), extractor.powerMW()), machine.clock());
        Double productivity = machine.productivity();
        if (productivity == null) {
            tally(unmeasuredMachines, machine.machineId());
            unmeasuredClockedMin += clocked.minMW();
            unmeasuredClockedMax += clocked.maxMW();
            return;
        }
        if (recipe != null) {
            for (ItemRate rate : recipe.productRates()) {
                flow(rate.item()).produced += rate.rate().perMinute() * machine.clock() * productivity;
            }
        }
        consume(machine.machineId(), clocked, productivity);
        if (productivity < FactoryReportUseCase.UNDERUSE_THRESHOLD) {
            counts[1]++;
            Group group = groups.computeIfAbsent(new GroupKey(null, machine.machineId(), resource), key -> new Group(
                    key, extractor.name(), recipe == null ? null : recipe.products().getFirst().item().value(),
                    recipe != null));
            if (recipe != null) {
                group.lost += recipe.productRates().getFirst().rate().perMinute() * machine.clock()
                        * (1 - productivity);
            }
            boolean blocked = machine.outputs().stream().anyMatch(stack -> stack.count() > 0);
            group.machines.add(new UnderusedMachine(productivity, machine.clock(), machine.position(),
                    blocked ? Cause.OUTPUT_BLOCKED : null, null));
        }
    }

    private void generation(SnapshotMachine machine) {
        double machineCapacity = machine.capacityMW() == null ? 0 : machine.capacityMW();
        Double productivity = machine.productivity();
        if (productivity == null) {
            tally(unmeasuredMachines, machine.machineId());
            unmeasuredCapacity += machineCapacity;
            return;
        }
        produced += machineCapacity * productivity;
        capacity += machineCapacity;
        Produced line = productionByMachine.computeIfAbsent(machine.machineId(), id -> new Produced());
        line.count++;
        line.produced += machineCapacity * productivity;
        line.capacity += machineCapacity;
    }

    /** Une pompe de pipeline : sa consommation à l'instant de la sauvegarde, sans horloge ni productivité (D-124). */
    private void consumer(SnapshotMachine machine) {
        if (machine.instantMW() == null) {
            // Sans mesure : pas une pompe à 0 MW.
            tally(unmeasuredMachines, machine.machineId());
            return;
        }
        double instant = machine.instantMW();
        consume(machine.machineId(), new PowerRange(instant, instant), 1.0);
    }

    /** Ajoute {@code clocked} × {@code productivity} à la consommation, et {@code clocked} à côté. */
    private void consume(String machineId, PowerRange clocked, double productivity) {
        Consumed line = consumptionByMachine.computeIfAbsent(machineId, id -> new Consumed());
        line.count++;
        line.min += clocked.minMW() * productivity;
        line.max += clocked.maxMW() * productivity;
        consumedMin += clocked.minMW() * productivity;
        consumedMax += clocked.maxMW() * productivity;
        clockedMin += clocked.minMW();
        clockedMax += clocked.maxMW();
    }

    /** Loi de l'horloge (T4) sur chaque borne ; l'horloge du relevé vaut 1 pour 100 %. */
    private static PowerRange clockedPower(PowerRange power, double clock) {
        double factor = Math.pow(clock, RecipeUsage.CLOCK_EXPONENT);
        return new PowerRange(power.minMW() * factor, power.maxMW() * factor);
    }

    /**
     * Cause d'une sous-utilisation (D-123) : le premier ingrédient solide dont les emplacements d'entrée tiennent moins
     * que la quantité d'un cycle, {@code null} si aucun. Un fluide n'est pas cherché : il passe par les tuyaux et non
     * par les emplacements, que le relevé ne lit pas ; le chercher accuserait à tort toute raffinerie.
     */
    private String missingItem(SnapshotMachine machine, Recipe recipe) {
        for (ItemAmount ingredient : recipe.ingredients()) {
            boolean fluid = catalog.item(ingredient.item()).map(item -> item.form().isFluid()).orElse(false);
            if (!fluid && held(machine.inputs(), ingredient.item()) < ingredient.quantity()) {
                return ingredient.item().value();
            }
        }
        return null;
    }

    private static double held(List<Stack> stacks, ItemId item) {
        return stacks.stream().filter(stack -> stack.itemId().equals(item.value())).mapToDouble(Stack::count).sum();
    }

    // --- Assemblage

    private List<FactoryReport.ItemBalance> balance() {
        Comparator<FactoryReport.ItemBalance> byName = NameOrder.<FactoryReport.ItemBalance>of(locale,
                b -> itemName(b.itemId()), FactoryReport.ItemBalance::itemId);
        return flows.entrySet().stream()
                .filter(e -> e.getValue().productionUnknown || !new Rate(e.getValue().produced).isZero()
                        || !new Rate(e.getValue().consumed).isZero())
                .map(e -> new FactoryReport.ItemBalance(e.getKey().value(), e.getValue().produced,
                        e.getValue().consumed, e.getValue().produced - e.getValue().consumed,
                        e.getValue().productionUnknown))
                .sorted(Comparator.comparingDouble(FactoryReport.ItemBalance::netPerMinute).thenComparing(byName))
                .toList();
    }

    private List<UnderusedGroup> underused() {
        Comparator<Group> byName = NameOrder.<Group>of(locale, g -> g.name, g -> g.key.toString());
        Comparator<Group> byLoss = Comparator.comparing(g -> g.lossKnown ? g.lost : null,
                Comparator.nullsLast(Comparator.reverseOrder()));
        return groups.values().stream().sorted(byLoss.thenComparing(byName))
                .map(g -> new UnderusedGroup(g.key.recipeId, g.key.recipeId == null ? null : g.name, g.key.machineId,
                        machineName(g.key.machineId), g.key.resourceItemId, g.lostItemId,
                        g.lossKnown ? g.lost : null, g.machines.size(),
                        g.machines.stream().sorted(Comparator.comparingDouble(UnderusedMachine::productivity))
                                .toList()))
                .toList();
    }

    private List<FactoryReport.ExtractorGroup> extractors() {
        Comparator<Map.Entry<ExtractorKey, int[]>> byName = NameOrder.<Map.Entry<ExtractorKey, int[]>>of(locale,
                e -> displayedMachine(e.getKey().machineId),
                e -> e.getKey().machineId + "|" + e.getKey().resourceItemId);
        return extractors.entrySet().stream().sorted(byName)
                .map(e -> new FactoryReport.ExtractorGroup(e.getKey().machineId, machineName(e.getKey().machineId),
                        e.getKey().resourceItemId, e.getValue()[0], e.getValue()[1]))
                .toList();
    }

    private FactoryReport.Power power() {
        Comparator<FactoryReport.Consumption> consumedByName = NameOrder.<FactoryReport.Consumption>of(locale,
                c -> displayedMachine(c.machineId()), FactoryReport.Consumption::machineId);
        Comparator<FactoryReport.Production> producedByName = NameOrder.<FactoryReport.Production>of(locale,
                p -> displayedMachine(p.machineId()), FactoryReport.Production::machineId);
        List<FactoryReport.Consumption> consumption = consumptionByMachine.entrySet().stream()
                .map(e -> new FactoryReport.Consumption(e.getKey(), machineName(e.getKey()), e.getValue().count, e.getValue().min,
                        e.getValue().max, (e.getValue().min + e.getValue().max) / 2))
                .sorted(Comparator.comparingDouble(FactoryReport.Consumption::averageMW).reversed()
                        .thenComparing(consumedByName))
                .toList();
        List<FactoryReport.Production> production = productionByMachine.entrySet().stream()
                .map(e -> new FactoryReport.Production(e.getKey(), machineName(e.getKey()), e.getValue().count, e.getValue().produced,
                        e.getValue().capacity))
                .sorted(Comparator.comparingDouble(FactoryReport.Production::producedMW).reversed()
                        .thenComparing(producedByName))
                .toList();
        double average = (consumedMin + consumedMax) / 2;
        return new FactoryReport.Power(consumedMin, consumedMax, average, clockedMin, clockedMax, unmeasuredClockedMin,
                unmeasuredClockedMax, produced, capacity, unmeasuredCapacity, produced - average, consumption,
                production);
    }

    // --- Progression (D-122)

    /** Les schematics du relevé : ceux que le catalogue connaît, dans l'ordre reçu, sans doublon, et le nombre des autres. */
    private record Schematics(List<Schematic> known, int unknown) {
    }

    private Schematics schematics() {
        List<Schematic> known = new ArrayList<>();
        int unknown = 0;
        for (String id : new LinkedHashSet<>(snapshot.schematicIds())) {
            Optional<Schematic> schematic = catalog.schematic(SchematicId.of(id));
            if (schematic.isPresent()) {
                known.add(schematic.get());
            } else {
                unknown++;
            }
        }
        return new Schematics(known, unknown);
    }

    private FactoryReport.Progress progress(Schematics schematics) {
        List<Schematic> known = schematics.known;
        Integer highest = known.stream().filter(ReportComputation::isMilestone).map(Schematic::tier)
                .max(Comparator.naturalOrder()).orElse(null);
        long bought = highest == null ? 0 : known.stream().filter(s -> isMilestone(s) && s.tier() == highest).count();
        long total = highest == null ? 0
                : catalog.schematics().stream().filter(s -> isMilestone(s) && s.tier() == highest).count();
        Set<RecipeId> alternates = new HashSet<>();
        known.stream().filter(s -> s.type() == SchematicType.ALTERNATE)
                .forEach(s -> alternates.addAll(s.unlockedRecipes()));
        return new FactoryReport.Progress(known.stream().map(s -> s.id().value()).toList(), highest, (int) bought,
                (int) total, (int) known.stream().filter(s -> s.type() == SchematicType.MAM).count(),
                catalog.recipes().stream().map(Recipe::id).filter(alternates::contains).map(RecipeId::value).toList());
    }

    /** Un jalon du HUB hors événement : seuls ceux-là font un palier (D-05). */
    private static boolean isMilestone(Schematic schematic) {
        return schematic.type() == SchematicType.MILESTONE && !schematic.event();
    }

    // --- Utilitaires

    private Flow flow(ItemId item) {
        return flows.computeIfAbsent(item, id -> new Flow());
    }

    private String itemName(String id) {
        return catalog.item(ItemId.of(id)).map(Item::name).orElse(id);
    }

    /** Nom de la machine dans la langue du catalogue, {@code null} si l'id lui est inconnu. */
    private String machineName(String id) {
        return catalog.machine(MachineId.of(id)).map(Machine::name).orElse(null);
    }

    /** Nom de la machine pour les tris : l'id à défaut de nom. */
    private String displayedMachine(String id) {
        String name = machineName(id);
        return name == null ? id : name;
    }

    private String recipeName(String id) {
        return catalog.recipe(RecipeId.of(id)).map(Recipe::name).orElse(null);
    }

    private static void tally(Map<String, Integer> counts, String id) {
        counts.merge(id, 1, Integer::sum);
    }

    /** Les comptes par id, du plus nombreux au moins nombreux, puis par id. */
    private static List<IdCount> counts(Map<String, Integer> counts, Function<String, String> names) {
        return counts.entrySet().stream().map(e -> new IdCount(e.getKey(), names.apply(e.getKey()), e.getValue()))
                .sorted(Comparator.comparingInt(IdCount::count).reversed().thenComparing(IdCount::id)).toList();
    }

    // --- Accumulateurs

    private static final class Flow {
        double produced;
        double consumed;
        boolean productionUnknown;
    }

    private record GroupKey(String recipeId, String machineId, String resourceItemId) {
    }

    private record ExtractorKey(String machineId, String resourceItemId) {
    }

    /** Un groupe du bloc 2 ; lossKnown est faux pour un extracteur dont le débit n est pas lu (D-117). */
    private static final class Group {
        final GroupKey key;
        final String name;
        final String lostItemId;
        final boolean lossKnown;
        final List<UnderusedMachine> machines = new ArrayList<>();
        double lost;

        Group(GroupKey key, String name, String lostItemId, boolean lossKnown) {
            this.key = key;
            this.name = name;
            this.lostItemId = lostItemId;
            this.lossKnown = lossKnown;
        }
    }

    private static final class Consumed {
        int count;
        double min;
        double max;
    }

    private static final class Produced {
        int count;
        double produced;
        double capacity;
    }
}
