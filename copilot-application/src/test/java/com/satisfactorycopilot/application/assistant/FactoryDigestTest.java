package com.satisfactorycopilot.application.assistant;

import com.satisfactorycopilot.application.factory.FactoryReport;
import com.satisfactorycopilot.application.factory.FactoryReport.Cause;
import com.satisfactorycopilot.application.factory.FactoryReport.ItemBalance;
import com.satisfactorycopilot.application.factory.FactoryReport.Power;
import com.satisfactorycopilot.application.factory.FactoryReport.UnderusedGroup;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class FactoryDigestTest {

    private final String digest = FactoryDigest.of(SampleReport.report(), SampleReport.ITEM_NAME);

    private static String section(String digest, String title) {
        int start = digest.indexOf("## " + title);
        assertThat(start).as("section « %s »", title).isNotNegative();
        int end = digest.indexOf("\n## ", start + 1);
        return end < 0 ? digest.substring(start) : digest.substring(start, end);
    }

    private static FactoryReport withPower(FactoryReport report, Power power) {
        return new FactoryReport(report.balance(), report.underused(), report.extractors(), power,
                report.unmeasured(), report.progress(), report.ignored());
    }

    @Test
    void names_in_inline_lists_are_cleaned_of_line_breaks_and_pipes() {
        FactoryReport base = SampleReport.report();
        String bad = "Mach\n| ine\r";
        Power power = new Power(1, 1, 1, 1, 1, 0, 0, 1, 1, 0, 0,
                List.of(new FactoryReport.Consumption("Build_X_C", bad, 1, 1, 1, 1)),
                List.of(new FactoryReport.Production("Build_Y_C", bad, 1, 1, 1)));
        FactoryReport report = new FactoryReport(base.balance(), base.underused(), base.extractors(), power,
                new FactoryReport.Unmeasured(List.of(new FactoryReport.IdCount("R", bad, 1)),
                        List.of(new FactoryReport.IdCount("M", bad, 1))), base.progress(),
                new FactoryReport.Ignored(List.of(new FactoryReport.IdCount("R", bad, 1)),
                        List.of(new FactoryReport.IdCount("M", bad, 1)), 0,
                        List.of(new FactoryReport.IdCount("N", bad, 1))));

        String text = FactoryDigest.of(report, SampleReport.ITEM_NAME);

        assertThat(text).doesNotContain("Mach\n").doesNotContain("\r");
        assertThat(text).contains("1 × Mach \\| ine");
        assertThat(text.lines().filter(line -> line.contains("ine")).count()).isGreaterThanOrEqualTo(6);
    }

    @Test
    void the_digest_has_its_sections_in_order() {
        assertThat(digest.lines().filter(line -> line.startsWith("## ")))
                .containsExactly("## Bilan par item", "## Machines arrêtées ou sous-utilisées", "## Extracteurs",
                        "## Électricité", "## Progression de la sauvegarde", "## Éléments ignorés");
    }

    @Test
    void the_balance_lists_deficits_first_then_unknown_production_then_the_rest() {
        String balance = section(digest, "Bilan par item");

        assertThat(balance.lines().filter(line -> line.startsWith("| ") && !line.startsWith("| Item")))
                .containsExactly(
                        "| Plastique | Desc_Plastic_C | 30 | 45.5 | -15.5 | déficit |",
                        "| Pétrole brut | Desc_LiquidOil_C | inconnue | 90 | ≥ -90 | production inconnue |",
                        "| Caoutchouc | Desc_Rubber_C | 10 | 10 | 0 |",
                        "| Résidus de pétrole lourd | Desc_HeavyOilResidue_C | 15 | 0 | +15 |");
    }

    @Test
    void a_net_that_rounds_to_zero_is_neither_a_deficit_nor_minus_zero() {
        assertThat(digest).doesNotContain("-0 ").doesNotContain("-0.0")
                .contains("| Caoutchouc | Desc_Rubber_C | 10 | 10 | 0 |");
    }

    @Test
    void an_item_without_a_name_is_shown_by_its_id() {
        String text = FactoryDigest.of(SampleReport.report(), id -> null);

        assertThat(text).contains("| Desc_Plastic_C | Desc_Plastic_C | 30 |");
    }

    @Test
    void the_underused_groups_are_numbered_with_machine_recipe_count_loss_and_dominant_cause() {
        String groups = section(digest, "Machines arrêtées ou sous-utilisées");

        assertThat(groups.lines().filter(line -> line.startsWith("| G") && !line.startsWith("| Groupe")))
                .containsExactly(
                        "| G1 | Raffinerie | Plastique | 3 | 40 Plastique/min | entrée manquante : Caoutchouc (2/3) |",
                        "| G2 | Foreuse Mk.1 | extraction de Minerai de fer | 2 | production non lue | aucune cause lisible (2/2) |",
                        "| G3 | Build_Unknown_C | Gadget | 1 | 0 Caoutchouc/min | sortie bloquée (1/1) |");
        assertThat(groups).contains("factory_machines")
                .contains("Non mesurées, hors bilan : 2 × Plastique, 1 × Foreuse Mk.1.");
    }

    @Test
    void a_tie_between_causes_goes_to_the_missing_input() {
        FactoryReport report = SampleReport.report();
        UnderusedGroup tied = new UnderusedGroup("Recipe_Plastic_C", "Plastique", "Build_OilRefinery_C", "Raffinerie",
                null, "Desc_Plastic_C", 10.0, 2, List.of(
                SampleReport.machine(0.5, 1, Cause.OUTPUT_BLOCKED, null),
                SampleReport.machine(0.5, 1, Cause.INPUT_MISSING, "Desc_Rubber_C")));

        String text = FactoryDigest.of(new FactoryReport(report.balance(), List.of(tied), report.extractors(),
                report.power(), report.unmeasured(), report.progress(), report.ignored()), SampleReport.ITEM_NAME);

        assertThat(text)
                .contains("| G1 | Raffinerie | Plastique | 2 | 10 Plastique/min | entrée manquante : Caoutchouc (1/2) |");
    }

    @Test
    void the_extractors_point_to_the_group_of_their_underused_machines() {
        String extractors = section(digest, "Extracteurs");

        assertThat(extractors.lines().filter(line -> line.startsWith("| ") && !line.startsWith("| Machine")))
                .containsExactly("| Foreuse Mk.1 | Minerai de fer | 8 | 2 (G2) |",
                        "| Pompe à pétrole | Pétrole brut | 4 | 0 |");
        assertThat(extractors).contains("pureté des nœuds");
    }

    @Test
    void the_power_gives_production_consumption_range_gap_and_what_is_not_measured() {
        String power = section(digest, "Électricité");

        assertThat(power).contains("- Produite : 500 MW (capacité des générateurs mesurés : 600 MW)")
                .contains("- Consommée : 400–450 MW, moyenne 425 MW")
                .contains("- Écart (produite - consommée en moyenne) : +75 MW")
                .contains("- Hors mesure, non comptées : machines 5–6 MW à l'horloge ; générateurs 100 MW de capacité")
                .contains("- Consommation par type de machine (total du type, pas par machine) : 3 × Raffinerie : 315 MW ; 1 × Build_Unknown_C : 110 MW")
                .contains("- Production par type de générateur (total du type) : 2 × Générateur au charbon : 500 MW")
                .contains("carburant");
    }

    @Test
    void equal_consumption_bounds_give_a_single_value() {
        Power p = SampleReport.report().power();
        Power flat = new Power(425, 425, 425, p.clockedMinMW(), p.clockedMaxMW(), 0, 0, p.producedMW(),
                p.capacityMW(), 0, p.balanceMW(), p.consumption(), p.production());

        String text = FactoryDigest.of(withPower(SampleReport.report(), flat), SampleReport.ITEM_NAME);

        assertThat(section(text, "Électricité")).contains("- Consommée : 425 MW").doesNotContain("moyenne 425")
                .doesNotContain("Hors mesure");
    }

    @Test
    void a_negative_gap_is_signed() {
        Power p = SampleReport.report().power();
        Power short_ = new Power(p.consumedMinMW(), p.consumedMaxMW(), p.consumedAverageMW(), p.clockedMinMW(),
                p.clockedMaxMW(), 0, 0, 300, 400, 0, -125, p.consumption(), p.production());

        String text = FactoryDigest.of(withPower(SampleReport.report(), short_), SampleReport.ITEM_NAME);

        assertThat(section(text, "Électricité")).contains("- Écart (produite - consommée en moyenne) : -125 MW");
    }

    @Test
    void the_progression_gives_the_tier_the_milestones_the_research_and_the_owned_alternates() {
        assertThat(section(digest, "Progression de la sauvegarde"))
                .contains("- Palier le plus haut : 5 (jalons achetés : 3 sur 4)")
                .contains("- Recherches du MAM faites : 1")
                .contains("- Recettes alternatives possédées (1) : Recipe_Alternate_Plastic_1_C");
    }

    @Test
    void the_owned_alternates_are_listed_by_name_and_by_id_when_the_name_is_unknown() {
        FactoryReport report = SampleReport.report();
        FactoryReport.Progress progress = report.progress();
        FactoryReport two = new FactoryReport(report.balance(), report.underused(), report.extractors(),
                report.power(), report.unmeasured(), new FactoryReport.Progress(progress.schematicIds(),
                progress.highestTier(), progress.milestonesBought(), progress.milestonesTotal(),
                progress.mamResearchCount(), List.of("Recipe_Alternate_Plastic_1_C", "Recipe_Inconnue_C",
                "Recipe_Pipe_C")), report.ignored());

        String text = FactoryDigest.of(two, SampleReport.ITEM_NAME, id -> id.equals("Recipe_Pipe_C") ? "A | B"
                : SampleReport.RECIPE_NAME.apply(id));

        assertThat(section(text, "Progression de la sauvegarde")).contains(
                "- Recettes alternatives possédées (3) : Plastique alternatif, Recipe_Inconnue_C, A \\| B");
    }

    @Test
    void the_digest_opens_with_the_unit_line() {
        assertThat(digest).startsWith("Débits par minute ; les fluides sont en m³.\n");
    }

    @Test
    void a_save_without_any_milestone_says_so() {
        String text = FactoryDigest.of(SampleReport.empty(), SampleReport.ITEM_NAME);

        assertThat(section(text, "Progression de la sauvegarde")).contains("- Aucun jalon acheté")
                .contains("- Recherches du MAM faites : 0").contains("- Recettes alternatives possédées : 0");
    }

    @Test
    void the_ignored_elements_are_counted_by_kind() {
        assertThat(section(digest, "Éléments ignorés"))
                .contains("- Recettes absentes du catalogue : 2 × Recipe_Mod_C")
                .contains("- Schematics absents du catalogue : 4")
                .contains("- Machines sans recette : 1 × Raffinerie")
                .doesNotContain("Machines absentes du catalogue");
    }

    @Test
    void an_empty_report_gives_every_section_a_plain_sentence() {
        String text = FactoryDigest.of(SampleReport.empty(), SampleReport.ITEM_NAME);

        assertThat(text).contains("Aucun item produit ni consommé.")
                .contains("Aucune machine arrêtée ou sous-utilisée.")
                .contains("Aucun extracteur.")
                .contains("Aucun élément ignoré.")
                .doesNotContain("| Groupe |")
                .doesNotContain("Non mesurées");
    }

    @Test
    void the_same_report_gives_the_same_text_to_the_character() {
        assertThat(FactoryDigest.of(SampleReport.report(), SampleReport.ITEM_NAME)).isEqualTo(digest);
        assertThat(digest).doesNotContain("\r");
    }

    @Test
    void a_pipe_in_a_name_does_not_break_the_table() {
        FactoryReport report = SampleReport.report();
        FactoryReport withPipe = new FactoryReport(List.of(new ItemBalance("Desc_X_C", 1, 0, 1, false)),
                report.underused(), report.extractors(), report.power(), report.unmeasured(), report.progress(),
                report.ignored());

        String text = FactoryDigest.of(withPipe, id -> "A | B");

        assertThat(text).contains("| A \\| B | Desc_X_C | 1 | 0 | +1 |");
    }
}
