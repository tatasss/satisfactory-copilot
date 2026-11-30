package com.satisfactorycopilot.application.planning;

import com.satisfactorycopilot.application.FixtureCatalog;
import com.satisfactorycopilot.application.planning.InvalidPlanQueryException.Kind;
import com.satisfactorycopilot.domain.GameCatalog;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

class PlanQueryValidatorTest {

    private static final String OIL = "Desc_LiquidOil_C";
    private final GameCatalog catalog = FixtureCatalog.catalogSource().catalog();

    private static PlanQuery query(String mode, List<PlanQuery.Limit> limits) {
        return new PlanQuery(List.of(new PlanQuery.Target("Desc_Plastic_C", 10.0)), null, null, mode, limits);
    }

    private InvalidPlanQueryException rejected(PlanQuery query) {
        return catchThrowableOfType(InvalidPlanQueryException.class,
                () -> PlanQueryValidator.validate(query, catalog));
    }

    @Test
    void mode_and_limits_are_optional() {
        assertThatCode(() -> PlanQueryValidator.validate(query(null, null), catalog)).doesNotThrowAnyException();
    }

    @Test
    void both_modes_are_accepted() {
        assertThatCode(() -> PlanQueryValidator.validate(query("FIXED", null), catalog)).doesNotThrowAnyException();
        assertThatCode(() -> PlanQueryValidator.validate(query("MAXIMISE", null), catalog)).doesNotThrowAnyException();
    }

    @Test
    void an_unknown_mode_is_an_invalid_request() {
        InvalidPlanQueryException e = rejected(query("MAXIMUM", null));

        assertThat(e.kind()).isEqualTo(Kind.INVALID_REQUEST);
        assertThat(e.errors()).containsExactly(new FieldError("mode", "doit valoir FIXED ou MAXIMISE, reçu MAXIMUM"));
    }

    @Test
    void a_zero_limit_means_the_player_has_none_of_that_resource() {
        assertThatCode(() -> PlanQueryValidator.validate(query(null, List.of(new PlanQuery.Limit(OIL, 0.0))), catalog))
                .doesNotThrowAnyException();
    }

    @Test
    void a_limit_may_reach_one_million_per_minute() {
        // 1e6 : dix fois le plus grand maximum de la carte (minerai de fer, 92 100 /min), loin du bruit du solveur.
        assertThatCode(() -> PlanQueryValidator.validate(query(null, List.of(new PlanQuery.Limit(OIL, 1e6))), catalog))
                .doesNotThrowAnyException();
    }

    @Test
    void limit_values_are_checked_like_targets_but_from_zero() {
        InvalidPlanQueryException e = rejected(query(null, List.of(
                new PlanQuery.Limit(OIL, -1.0),
                new PlanQuery.Limit("Desc_Water_C", null),
                new PlanQuery.Limit("Desc_Rubber_C", Double.NaN),
                new PlanQuery.Limit("Desc_Plastic_C", 1_000_001.0))));

        assertThat(e.kind()).isEqualTo(Kind.INVALID_REQUEST);
        assertThat(e.errors()).containsExactly(
                new FieldError("resourceLimits[0].ratePerMinute", "doit être ≥ 0, reçu -1.0"),
                new FieldError("resourceLimits[1].ratePerMinute", "est obligatoire"),
                new FieldError("resourceLimits[2].ratePerMinute", "doit être un nombre fini"),
                new FieldError("resourceLimits[3].ratePerMinute", "supérieur au maximum de 1e6 /min, reçu 1000001.0"));
    }

    @Test
    void a_limit_needs_an_item_and_only_one_per_item() {
        InvalidPlanQueryException e = rejected(query(null, List.of(
                new PlanQuery.Limit(" ", 10.0), new PlanQuery.Limit(OIL, 10.0), new PlanQuery.Limit(OIL, 20.0))));

        assertThat(e.errors()).containsExactly(
                new FieldError("resourceLimits[0].itemId", "est obligatoire"),
                new FieldError("resourceLimits[2].itemId", "plafond en double : " + OIL));
    }

    @Test
    void a_null_limit_entry_is_rejected() {
        List<PlanQuery.Limit> limits = new java.util.ArrayList<>();
        limits.add(null);

        assertThat(rejected(query(null, limits)).errors())
                .containsExactly(new FieldError("resourceLimits[0]", "ne doit pas être nul"));
    }

    @Test
    void limits_only_apply_to_raw_resources_extracted_from_the_map() {
        InvalidPlanQueryException e = rejected(query(null, List.of(
                new PlanQuery.Limit("Desc_Inconnu_C", 10.0),
                new PlanQuery.Limit("Desc_Water_C", 10.0),
                new PlanQuery.Limit("Desc_Plastic_C", 10.0))));

        assertThat(e.kind()).isEqualTo(Kind.UNKNOWN_REFERENCE);
        assertThat(e.errors()).containsExactly(
                new FieldError("resourceLimits[0].itemId", "item inconnu : Desc_Inconnu_C"),
                new FieldError("resourceLimits[1].itemId",
                        "Eau (Desc_Water_C) n'a pas de plafond : son extraction est une recette, pas une source libre (D-09)"),
                new FieldError("resourceLimits[2].itemId",
                        "Desc_Plastic_C n'est pas une ressource brute plafonnable"));
    }

    private static PlanQuery research(String... ids) {
        return new PlanQuery(List.of(new PlanQuery.Target("Desc_Plastic_C", 10.0)), null, null, null, null,
                java.util.Arrays.asList(ids));
    }

    @Test
    void mam_research_is_optional_and_an_offered_one_is_accepted() {
        assertThatCode(() -> PlanQueryValidator.validate(research(), catalog)).doesNotThrowAnyException();
        assertThatCode(() -> PlanQueryValidator.validate(research("Research_Sulfur_LiquidFuel_C"), catalog))
                .doesNotThrowAnyException();
    }

    @Test
    void a_null_blank_or_repeated_mam_research_is_an_invalid_request() {
        InvalidPlanQueryException e = rejected(research(null, " ", "Research_Sulfur_LiquidFuel_C",
                "Research_Sulfur_LiquidFuel_C"));

        assertThat(e.kind()).isEqualTo(Kind.INVALID_REQUEST);
        assertThat(e.errors()).containsExactly(
                new FieldError("mamResearchIds[0]", "ne doit pas être nul"),
                new FieldError("mamResearchIds[1]", "est obligatoire, reçu une chaîne vide"),
                new FieldError("mamResearchIds[3]", "recherche en double : Research_Sulfur_LiquidFuel_C"));
    }

    @Test
    void an_unknown_or_not_offered_mam_research_is_an_unknown_reference() {
        InvalidPlanQueryException e = rejected(research("Research_Inconnue_C", "Schematic_5-1_C",
                "Research_Caterium_XenoZapper_C"));

        assertThat(e.kind()).isEqualTo(Kind.UNKNOWN_REFERENCE);
        assertThat(e.errors()).containsExactly(
                new FieldError("mamResearchIds[0]", "recherche inconnue : Research_Inconnue_C"),
                new FieldError("mamResearchIds[1]", "Schematic_5-1_C n'est pas une recherche du MAM proposée"),
                new FieldError("mamResearchIds[2]",
                        "Research_Caterium_XenoZapper_C n'est pas une recherche du MAM proposée"));
    }

    private static PlanQuery exact(Integer tier, List<String> research, String... schematics) {
        return new PlanQuery(List.of(new PlanQuery.Target("Desc_Plastic_C", 10.0)), null, tier, null, null, research,
                java.util.Arrays.asList(schematics));
    }

    @Test
    void exact_progression_alone_is_accepted_and_unknown_schematics_are_ignored() {
        assertThatCode(() -> PlanQueryValidator.validate(exact(null, null, "Schematic_5-1_C", "Schematic_Inconnu_C"),
                catalog)).doesNotThrowAnyException();
        assertThatCode(() -> PlanQueryValidator.validate(exact(null, List.of(), "Schematic_5-1_C"), catalog))
                .doesNotThrowAnyException();
    }

    @Test
    void exact_progression_with_a_tier_is_an_invalid_request() {
        InvalidPlanQueryException e = rejected(exact(5, null, "Schematic_5-1_C"));

        assertThat(e.kind()).isEqualTo(Kind.INVALID_REQUEST);
        assertThat(e.errors()).containsExactly(new FieldError("schematicIds",
                "La progression vient soit de la sauvegarde (schematicIds), soit du palier et des recherches du MAM, pas des deux."));
    }

    @Test
    void exact_progression_with_mam_research_is_an_invalid_request() {
        InvalidPlanQueryException e = rejected(exact(null, List.of("Research_Sulfur_LiquidFuel_C"), "Schematic_5-1_C"));

        assertThat(e.errors()).extracting(FieldError::field).containsExactly("schematicIds");
    }

    @Test
    void a_null_or_blank_schematic_id_is_an_invalid_request() {
        InvalidPlanQueryException e = rejected(exact(null, null, null, " "));

        assertThat(e.errors()).containsExactly(
                new FieldError("schematicIds[0]", "ne doit pas être nul"),
                new FieldError("schematicIds[1]", "est obligatoire, reçu une chaîne vide"));
    }
}
