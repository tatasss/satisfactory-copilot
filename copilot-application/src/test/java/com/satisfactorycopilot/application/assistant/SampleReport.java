package com.satisfactorycopilot.application.assistant;

import com.satisfactorycopilot.application.factory.FactoryReport;
import com.satisfactorycopilot.application.factory.FactoryReport.Cause;
import com.satisfactorycopilot.application.factory.FactoryReport.Consumption;
import com.satisfactorycopilot.application.factory.FactoryReport.ExtractorGroup;
import com.satisfactorycopilot.application.factory.FactoryReport.IdCount;
import com.satisfactorycopilot.application.factory.FactoryReport.Ignored;
import com.satisfactorycopilot.application.factory.FactoryReport.ItemBalance;
import com.satisfactorycopilot.application.factory.FactoryReport.Power;
import com.satisfactorycopilot.application.factory.FactoryReport.Production;
import com.satisfactorycopilot.application.factory.FactoryReport.Progress;
import com.satisfactorycopilot.application.factory.FactoryReport.Unmeasured;
import com.satisfactorycopilot.application.factory.FactoryReport.UnderusedGroup;
import com.satisfactorycopilot.application.factory.FactoryReport.UnderusedMachine;
import com.satisfactorycopilot.application.factory.Position;

import java.util.List;
import java.util.Map;
import java.util.function.Function;

/** Rapport d'usine écrit à la main pour les tests de l'assistant : chaque section du condensé y a de quoi dire. */
final class SampleReport {

    static final Map<String, String> NAMES = Map.of(
            "Desc_LiquidOil_C", "Pétrole brut",
            "Desc_Plastic_C", "Plastique",
            "Desc_Rubber_C", "Caoutchouc",
            "Desc_HeavyOilResidue_C", "Résidus de pétrole lourd",
            "Desc_OreIron_C", "Minerai de fer");

    /** Nom d'item du catalogue de l'appelant : l'id à défaut, comme le fait l'adaptateur. */
    static final Function<String, String> ITEM_NAME = id -> NAMES.get(id);

    /** Nom de recette du catalogue de l'appelant : {@code null} pour une recette inconnue. */
    static final Function<String, String> RECIPE_NAME = id -> id.equals("Recipe_Alternate_Plastic_1_C")
            ? "Plastique alternatif" : null;

    private SampleReport() {
    }

    static UnderusedMachine machine(double productivity, double clock, Cause cause, String causeItemId) {
        return new UnderusedMachine(productivity, clock, new Position(123456, -98765, 4321), cause, causeItemId);
    }

    /** Le rapport complet, dans l'ordre du serveur (net croissant : le pétrole, de production inconnue, est en tête). */
    static FactoryReport report() {
        return report(new Progress(List.of("Schematic_5-1_C", "Research_Sulfur_LiquidFuel_C"), 5, 3, 4, 1,
                List.of("Recipe_Alternate_Plastic_1_C")));
    }

    static FactoryReport report(Progress progress) {
        List<ItemBalance> balance = List.of(
                new ItemBalance("Desc_LiquidOil_C", 0, 90, -90, true),
                new ItemBalance("Desc_Plastic_C", 30, 45.5, -15.5, false),
                new ItemBalance("Desc_Rubber_C", 10, 10.004, -0.004, false),
                new ItemBalance("Desc_HeavyOilResidue_C", 15, 0, 15, false));
        List<UnderusedGroup> underused = List.of(
                new UnderusedGroup("Recipe_Plastic_C", "Plastique", "Build_OilRefinery_C", "Raffinerie", null,
                        "Desc_Plastic_C", 40.0, 3, List.of(
                        machine(0.2, 1, Cause.INPUT_MISSING, "Desc_Rubber_C"),
                        machine(0.3, 1.5, Cause.INPUT_MISSING, "Desc_Rubber_C"),
                        machine(0.5, 1, Cause.OUTPUT_BLOCKED, null))),
                new UnderusedGroup(null, null, "Build_MinerMk1_C", "Foreuse Mk.1", "Desc_OreIron_C", null, null, 2,
                        List.of(machine(0, 1, null, null), machine(0.1, 1, null, null))),
                new UnderusedGroup("Recipe_Gadget_C", "Gadget", "Build_Unknown_C", null, null, "Desc_Rubber_C", 0.004,
                        1, List.of(machine(0.9, 1, Cause.OUTPUT_BLOCKED, null))));
        List<ExtractorGroup> extractors = List.of(
                new ExtractorGroup("Build_MinerMk1_C", "Foreuse Mk.1", "Desc_OreIron_C", 8, 2),
                new ExtractorGroup("Build_OilPump_C", "Pompe à pétrole", "Desc_LiquidOil_C", 4, 0));
        Power power = new Power(400, 450, 425, 500, 520, 5, 6, 500, 600, 100, 75,
                List.of(new Consumption("Build_OilRefinery_C", "Raffinerie", 3, 300, 330, 315),
                        new Consumption("Build_Unknown_C", null, 1, 100, 120, 110)),
                List.of(new Production("Build_GeneratorCoal_C", "Générateur au charbon", 2, 500, 600)));
        Unmeasured unmeasured = new Unmeasured(List.of(new IdCount("Recipe_Plastic_C", "Plastique", 2)),
                List.of(new IdCount("Build_MinerMk1_C", "Foreuse Mk.1", 1)));
        Ignored ignored = new Ignored(List.of(new IdCount("Recipe_Mod_C", null, 2)), List.of(), 4,
                List.of(new IdCount("Build_OilRefinery_C", "Raffinerie", 1)));
        return new FactoryReport(balance, underused, extractors, power, unmeasured, progress, ignored);
    }

    /** Un rapport sans rien à dire : sections vides, progression vide. */
    static FactoryReport empty() {
        return new FactoryReport(List.of(), List.of(), List.of(),
                new Power(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, List.of(), List.of()),
                new Unmeasured(List.of(), List.of()), new Progress(List.of(), null, 0, 0, 0, List.of()),
                new Ignored(List.of(), List.of(), 0, List.of()));
    }
}
