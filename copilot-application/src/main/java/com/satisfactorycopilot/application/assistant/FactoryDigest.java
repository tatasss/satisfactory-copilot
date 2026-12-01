package com.satisfactorycopilot.application.assistant;

import com.satisfactorycopilot.application.factory.FactoryReport;
import com.satisfactorycopilot.application.factory.FactoryReport.Cause;
import com.satisfactorycopilot.application.factory.FactoryReport.ExtractorGroup;
import com.satisfactorycopilot.application.factory.FactoryReport.IdCount;
import com.satisfactorycopilot.application.factory.FactoryReport.ItemBalance;
import com.satisfactorycopilot.application.factory.FactoryReport.Power;
import com.satisfactorycopilot.application.factory.FactoryReport.UnderusedGroup;
import com.satisfactorycopilot.application.factory.FactoryReport.UnderusedMachine;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Le condensé d'une usine pour le prompt système de l'assistant (D-128) : une fonction pure du rapport et des noms
 * d'items, en français, en tableaux markdown compacts. Le même rapport donne toujours le même texte, au caractère près
 * et sans date, pour que le cache du prompt serve d'une question à l'autre.
 * <p>
 * Les groupes de machines sous-utilisées y sont numérotés G1, G2… dans l'ordre du rapport ({@link #groupId}) ; l'outil
 * {@code factory_machines} reprend ces numéros. Les nombres sont arrondis à deux décimales au plus, avec le point
 * décimal et sans séparateur de milliers, et ne s'écrivent jamais « -0 ».
 */
public final class FactoryDigest {

    /** Nombre de lignes au plus dans la répartition de la consommation par machine. */
    private static final int MAX_CONSUMERS = 10;

    private static final String NL = String.valueOf((char) 10);

    private final FactoryReport report;
    private final Function<String, String> itemName;
    private final Function<String, String> recipeName;

    private FactoryDigest(FactoryReport report, Function<String, String> itemName,
                          Function<String, String> recipeName) {
        this.report = report;
        this.itemName = itemName;
        this.recipeName = recipeName;
    }

    /**
     * @param report   le rapport de l'usine
     * @param itemName nom d'un item par son id ; {@code null} ou vide pour un item inconnu, l'id est alors montré
     */
    public static String of(FactoryReport report, Function<String, String> itemName) {
        return of(report, itemName, id -> id);
    }

    /**
     * @param recipeName nom d'une recette par son id, pour les alternatives possédées ; {@code null} ou vide pour une
     *                   recette inconnue, l'id est alors montré
     */
    public static String of(FactoryReport report, Function<String, String> itemName,
                            Function<String, String> recipeName) {
        return new FactoryDigest(report, itemName, recipeName).text();
    }

    /** Numéro de groupe vu par le modèle : le rang dans {@link FactoryReport#underused()}, à partir de 1. */
    static String groupId(int index) {
        return "G" + (index + 1);
    }

    private String text() {
        List<String> lines = new ArrayList<>();
        lines.add("Débits par minute ; les fluides sont en m³.");
        lines.add("Condensé de l'usine. Débits au débit réel mesuré par le jeu ; « Id » est l'identifiant d'item à"
                + " donner aux outils.");
        balance(lines);
        groups(lines);
        extractors(lines);
        power(lines);
        progress(lines);
        ignored(lines);
        return String.join(NL, lines);
    }

    // --- Bilan

    private void balance(List<String> lines) {
        lines.add("");
        lines.add("## Bilan par item");
        if (report.balance().isEmpty()) {
            lines.add("Aucun item produit ni consommé.");
            return;
        }
        List<ItemBalance> deficits = new ArrayList<>();
        List<ItemBalance> unknown = new ArrayList<>();
        List<ItemBalance> rest = new ArrayList<>();
        for (ItemBalance item : report.balance()) {
            if (item.productionUnknown()) {
                unknown.add(item);
            } else if (number(item.netPerMinute()).startsWith("-")) {
                deficits.add(item);
            } else {
                rest.add(item);
            }
        }
        lines.add(row("Item", "Id", "Produit", "Consommé", "Net", "État"));
        lines.add("|---|---|---|---|---|---|");
        deficits.forEach(item -> lines.add(balanceRow(item, "déficit")));
        unknown.forEach(item -> lines.add(balanceRow(item, "production inconnue")));
        rest.forEach(item -> lines.add(balanceRow(item, "")));
    }

    private String balanceRow(ItemBalance item, String state) {
        String produced = item.productionUnknown() ? "inconnue" : number(item.producedPerMinute());
        String net = (item.productionUnknown() ? "≥ " : "") + signed(item.netPerMinute());
        return row(name(item.itemId()), item.itemId(), produced, number(item.consumedPerMinute()), net, state);
    }

    // --- Machines sous-utilisées

    private void groups(List<String> lines) {
        lines.add("");
        lines.add("## Machines arrêtées ou sous-utilisées");
        List<UnderusedGroup> groups = report.underused();
        if (groups.isEmpty()) {
            lines.add("Aucune machine arrêtée ou sous-utilisée.");
        } else {
            lines.add("Productivité sous 95 %, groupées par recette (ou par extracteur et ressource), la plus grosse"
                    + " perte en tête. Détail d'un groupe (productivité, horloge, position) : outil factory_machines.");
            lines.add(row("Groupe", "Machine", "Recette", "Nombre", "Perte", "Cause dominante"));
            lines.add("|---|---|---|---|---|---|");
            for (int i = 0; i < groups.size(); i++) {
                UnderusedGroup group = groups.get(i);
                lines.add(row(groupId(i), orId(group.machineName(), group.machineId()), recipeCell(group),
                        String.valueOf(group.count()), lossCell(group), dominantCause(group)));
            }
        }
        List<String> unmeasured = new ArrayList<>();
        report.unmeasured().recipes().forEach(entry -> unmeasured.add(counted(entry)));
        report.unmeasured().machines().forEach(entry -> unmeasured.add(counted(entry)));
        if (!unmeasured.isEmpty()) {
            lines.add("Non mesurées, hors bilan : " + String.join(", ", unmeasured) + ".");
        }
    }

    private String recipeCell(UnderusedGroup group) {
        if (group.recipeId() != null) {
            return orId(group.recipeName(), group.recipeId());
        }
        return group.resourceItemId() != null ? "extraction de " + name(group.resourceItemId()) : "extraction";
    }

    private String lossCell(UnderusedGroup group) {
        if (group.lostPerMinute() == null || group.lostItemId() == null) {
            return "production non lue";
        }
        return number(group.lostPerMinute()) + " " + name(group.lostItemId()) + "/min";
    }

    /** Clé d'une cause : l'entrée manquante d'abord, puis la sortie bloquée, puis l'absence de cause, par item. */
    private record CauseKey(int rank, String item) {
        static final Comparator<CauseKey> ORDER = Comparator.comparingInt(CauseKey::rank)
                .thenComparing(CauseKey::item, Comparator.nullsFirst(Comparator.naturalOrder()));

        static CauseKey of(UnderusedMachine machine) {
            if (machine.cause() == Cause.INPUT_MISSING) {
                return new CauseKey(0, machine.causeItemId());
            }
            return new CauseKey(machine.cause() == Cause.OUTPUT_BLOCKED ? 1 : 2, null);
        }
    }

    /** La cause la plus fréquente du groupe, avec sa part ; à égalité, l'ordre de {@link CauseKey}. */
    private String dominantCause(UnderusedGroup group) {
        Map<CauseKey, Integer> counts = new TreeMap<>(CauseKey.ORDER);
        group.machines().forEach(machine -> counts.merge(CauseKey.of(machine), 1, Integer::sum));
        CauseKey best = null;
        int bestCount = 0;
        for (Map.Entry<CauseKey, Integer> entry : counts.entrySet()) {
            if (entry.getValue() > bestCount) {
                best = entry.getKey();
                bestCount = entry.getValue();
            }
        }
        if (best == null) {
            return "aucune cause lisible";
        }
        String share = " (" + bestCount + "/" + group.machines().size() + ")";
        return switch (best.rank()) {
            case 0 -> "entrée manquante" + (best.item() == null ? "" : " : " + name(best.item())) + share;
            case 1 -> "sortie bloquée" + share;
            default -> "aucune cause lisible" + share;
        };
    }

    // --- Extracteurs

    private void extractors(List<String> lines) {
        lines.add("");
        lines.add("## Extracteurs");
        if (report.extractors().isEmpty()) {
            lines.add("Aucun extracteur.");
            return;
        }
        lines.add(row("Machine", "Ressource", "Nombre", "Sous-utilisés"));
        lines.add("|---|---|---|---|");
        for (ExtractorGroup extractor : report.extractors()) {
            String underused = String.valueOf(extractor.underusedCount());
            int group = extractor.underusedCount() > 0 ? groupOf(extractor) : -1;
            lines.add(row(orId(extractor.machineName(), extractor.machineId()),
                    extractor.resourceItemId() != null ? name(extractor.resourceItemId()) : "ressource inconnue",
                    String.valueOf(extractor.count()), group < 0 ? underused : underused + " (" + groupId(group) + ")"));
        }
        lines.add("La production des extracteurs hors eau n'est pas lue (pureté des nœuds inconnue).");
    }

    /** Rang du groupe sous-utilisé de cet extracteur, -1 s'il n'y en a pas. */
    private int groupOf(ExtractorGroup extractor) {
        List<UnderusedGroup> groups = report.underused();
        for (int i = 0; i < groups.size(); i++) {
            UnderusedGroup group = groups.get(i);
            if (group.recipeId() == null && Objects.equals(group.machineId(), extractor.machineId())
                    && Objects.equals(group.resourceItemId(), extractor.resourceItemId())) {
                return i;
            }
        }
        return -1;
    }

    // --- Électricité

    private void power(List<String> lines) {
        Power power = report.power();
        lines.add("");
        lines.add("## Électricité");
        lines.add("- Produite : " + number(power.producedMW()) + " MW (capacité des générateurs mesurés : "
                + number(power.capacityMW()) + " MW)");
        String consumed = "- Consommée : " + range(power.consumedMinMW(), power.consumedMaxMW()) + " MW";
        if (!number(power.consumedMinMW()).equals(number(power.consumedMaxMW()))) {
            consumed += ", moyenne " + number(power.consumedAverageMW()) + " MW";
        }
        lines.add(consumed);
        lines.add("- Écart (produite - consommée en moyenne) : " + signed(power.balanceMW()) + " MW");
        List<String> unmeasured = new ArrayList<>();
        if (power.unmeasuredClockedMaxMW() > 0) {
            unmeasured.add("machines " + range(power.unmeasuredClockedMinMW(), power.unmeasuredClockedMaxMW())
                    + " MW à l'horloge");
        }
        if (power.unmeasuredCapacityMW() > 0) {
            unmeasured.add("générateurs " + number(power.unmeasuredCapacityMW()) + " MW de capacité");
        }
        if (!unmeasured.isEmpty()) {
            lines.add("- Hors mesure, non comptées : " + String.join(" ; ", unmeasured));
        }
        if (!power.consumption().isEmpty()) {
            List<String> shown = power.consumption().stream().limit(MAX_CONSUMERS)
                    .map(c -> c.count() + " × " + inline(orId(c.machineName(), c.machineId())) + " : " + number(c.averageMW())
                            + " MW")
                    .collect(Collectors.toCollection(ArrayList::new));
            if (power.consumption().size() > MAX_CONSUMERS) {
                shown.add("… et " + (power.consumption().size() - MAX_CONSUMERS) + " autres");
            }
            lines.add("- Consommation par type de machine (total du type, pas par machine) : " + String.join(" ; ", shown));
        }
        if (!power.production().isEmpty()) {
            lines.add("- Production par type de générateur (total du type) : " + power.production().stream()
                    .map(p -> p.count() + " × " + inline(orId(p.machineName(), p.machineId())) + " : " + number(p.producedMW())
                            + " MW")
                    .collect(Collectors.joining(" ; ")));
        }
        lines.add("Le carburant brûlé par les générateurs n'est pas lu : le bilan des combustibles ne compte pas ce"
                + " qu'ils consomment.");
    }

    // --- Progression et éléments ignorés

    private void progress(List<String> lines) {
        FactoryReport.Progress progress = report.progress();
        lines.add("");
        lines.add("## Progression de la sauvegarde");
        lines.add(progress.highestTier() == null ? "- Aucun jalon acheté"
                : "- Palier le plus haut : " + progress.highestTier() + " (jalons achetés : "
                + progress.milestonesBought() + " sur " + progress.milestonesTotal() + ")");
        lines.add("- Recherches du MAM faites : " + progress.mamResearchCount());
        List<String> alternates = progress.alternateRecipeIds();
        lines.add(alternates.isEmpty() ? "- Recettes alternatives possédées : 0"
                : "- Recettes alternatives possédées (" + alternates.size() + ") : " + alternates.stream()
                .map(id -> inline(recipeLabel(id))).collect(Collectors.joining(", ")));
    }

    private void ignored(List<String> lines) {
        FactoryReport.Ignored ignored = report.ignored();
        lines.add("");
        lines.add("## Éléments ignorés");
        List<String> found = new ArrayList<>();
        if (!ignored.unknownRecipes().isEmpty()) {
            found.add("- Recettes absentes du catalogue : " + countedList(ignored.unknownRecipes()));
        }
        if (!ignored.unknownMachines().isEmpty()) {
            found.add("- Machines absentes du catalogue : " + countedList(ignored.unknownMachines()));
        }
        if (ignored.unknownSchematics() > 0) {
            found.add("- Schematics absents du catalogue : " + ignored.unknownSchematics());
        }
        if (!ignored.noRecipe().isEmpty()) {
            found.add("- Machines sans recette : " + countedList(ignored.noRecipe()));
        }
        if (found.isEmpty()) {
            lines.add("Aucun élément ignoré.");
        } else {
            lines.add("Laissés hors du bilan :");
            lines.addAll(found);
        }
    }

    // --- Mise en forme

    private String name(String itemId) {
        String name = itemName.apply(itemId);
        return name == null || name.isBlank() ? itemId : name;
    }

    private String recipeLabel(String recipeId) {
        String name = recipeName.apply(recipeId);
        return name == null || name.isBlank() ? recipeId : name;
    }

    private static String orId(String name, String id) {
        return name != null ? name : id;
    }

    private static String counted(IdCount entry) {
        return entry.count() + " × " + inline(orId(entry.name(), entry.id()));
    }

    /** Un nom dans une liste en ligne : sauts de ligne en espaces, trait vertical protégé, comme dans {@link #row}. */
    private static String inline(String text) {
        return text.replace("|", "\\|").replace((char) 10, ' ').replace((char) 13, ' ');
    }

    private static String countedList(List<IdCount> entries) {
        return entries.stream().map(FactoryDigest::counted).collect(Collectors.joining(", "));
    }

    /** Une ligne de tableau ; les cellules vides de fin sont omises, et le trait vertical est protégé dans une cellule. */
    private static String row(String... cells) {
        int last = cells.length;
        while (last > 0 && cells[last - 1].isEmpty()) {
            last--;
        }
        List<String> cleaned = new ArrayList<>();
        for (int i = 0; i < last; i++) {
            cleaned.add(cells[i].replace("|", "\\|").replace((char) 10, ' ').replace((char) 13, ' '));
        }
        return "| " + String.join(" | ", cleaned) + " |";
    }

    private static String range(double min, double max) {
        String low = number(min);
        String high = number(max);
        return low.equals(high) ? low : low + "–" + high;
    }

    /** Deux décimales au plus, sans zéros inutiles, jamais « -0 » : ce qui arrondit à zéro s'écrit « 0 ». */
    static String number(double value) {
        if (!Double.isFinite(value)) {
            return "?";
        }
        BigDecimal rounded = BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP);
        return rounded.signum() == 0 ? "0" : rounded.stripTrailingZeros().toPlainString();
    }

    private static String signed(double value) {
        String number = number(value);
        return number.equals("0") || number.startsWith("-") || number.equals("?") ? number : "+" + number;
    }
}
