package com.satisfactorycopilot.application.catalog;

import com.satisfactorycopilot.application.FixtureCatalog;
import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.RecipeId;
import com.satisfactorycopilot.domain.Schematic;
import com.satisfactorycopilot.domain.SchematicId;
import com.satisfactorycopilot.domain.SchematicType;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Locale;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class MamTreeTest {

    private static Schematic schematic(String id, SchematicType type, boolean event, String... recipes) {
        return new Schematic(SchematicId.of(id), id, type, 3,
                Set.copyOf(Arrays.stream(recipes).map(RecipeId::of).toList()), Set.of(), event, false);
    }

    @Test
    void the_tree_comes_from_the_class_name_prefix() {
        assertThat(MamTree.of(SchematicId.of("Research_Sulfur_RocketFuel_C"))).isEqualTo(MamTree.SULFUR);
        assertThat(MamTree.of(SchematicId.of("Research_Caterium_4_1_2_C"))).isEqualTo(MamTree.CATERIUM);
        assertThat(MamTree.of(SchematicId.of("Research_PowerSlugs_1_C"))).isEqualTo(MamTree.POWER_SLUGS);
        assertThat(MamTree.of(SchematicId.of("Research_Alien_ActiveSAM_C"))).isEqualTo(MamTree.ALIEN_TECHNOLOGY);
    }

    @Test
    void the_four_alien_creature_prefixes_share_one_tree() {
        assertThat(Set.of("Research_ACarapace_0_C", "Research_AO_Stinger_C", "Research_AOrgans_0_C",
                "Research_AOrganisms_1_C"))
                .allSatisfy(id -> assertThat(MamTree.of(SchematicId.of(id))).isEqualTo(MamTree.ALIEN_ORGANISMS));
    }

    @Test
    void an_unknown_prefix_or_name_falls_into_others_without_failing() {
        assertThat(MamTree.of(SchematicId.of("Research_Ficsonium_1_C"))).isEqualTo(MamTree.OTHERS);
        assertThat(MamTree.of(SchematicId.of("Schematic_5-1_C"))).isEqualTo(MamTree.OTHERS);
        assertThat(MamTree.of(SchematicId.of("Research_"))).isEqualTo(MamTree.OTHERS);
    }

    @Test
    void trees_have_french_names_and_others_comes_last() {
        assertThat(MamTree.SULFUR.label(Locale.FRENCH)).isEqualTo("Soufre");
        assertThat(MamTree.ALIEN_ORGANISMS.label(Locale.FRENCH)).isEqualTo("Organismes aliens");
        assertThat(MamTree.SULFUR.id()).isEqualTo("sulfur");
        assertThat(MamTree.values()[MamTree.values().length - 1]).isEqualTo(MamTree.OTHERS);
        assertThat(MamTree.OTHERS.id()).isEqualTo("other");
    }

    @Test
    void trees_are_named_in_english_for_any_language_but_french() {
        // Lot G : avec des données en anglais, « Soufre » côtoyait des recherches et des recettes en anglais.
        assertThat(MamTree.SULFUR.label(Locale.forLanguageTag("en-US"))).isEqualTo("Sulfur");
        assertThat(MamTree.POWER_SLUGS.label(Locale.forLanguageTag("en-US"))).isEqualTo("Power Slugs");
        assertThat(MamTree.SULFUR.label(Locale.GERMAN)).isEqualTo("Sulfur");
        assertThat(MamTree.OTHERS.label(Locale.forLanguageTag("en-US"))).isEqualTo("Other");
        assertThat(MamTree.OTHERS.label(Locale.forLanguageTag("fr-CA"))).isEqualTo("Autres");
    }

    private final GameCatalog catalog = FixtureCatalog.catalogSource().catalog();

    private Schematic fixture(String id) {
        return catalog.schematic(SchematicId.of(id)).orElseThrow();
    }

    @Test
    void only_non_event_mam_research_with_a_recipe_is_offered() {
        assertThat(MamTree.offered(catalog, fixture("Research_Sulfur_LiquidFuel_C"))).isTrue();
        // Bâtiment ou équipement seulement : le catalogue n'a gardé aucune recette.
        assertThat(MamTree.offered(catalog, fixture("Research_Caterium_XenoZapper_C"))).isFalse();
        assertThat(MamTree.offered(catalog, fixture("Schematic_5-1_C"))).isFalse();
        assertThat(MamTree.offered(catalog, schematic("Research_XMas_1_C", SchematicType.MAM, true,
                "Recipe_LiquidFuel_C"))).isFalse();
    }

    @Test
    void a_research_also_unlocks_the_recipes_of_the_schematics_it_grants() {
        // Comme « Turbocarburant » en jeu, qui accorde le schematic de l'alternative du turbocarburant.
        assertThat(MamTree.recipes(catalog, fixture("Research_Mycelia_ResidualFuel_C"))).containsExactlyInAnyOrder(
                RecipeId.of("Recipe_Alternate_ResidualFuel_C"), RecipeId.of("Recipe_Alternate_Plastic_1_C"));
        assertThat(MamTree.recipes(catalog, fixture("Research_Sulfur_LiquidFuel_C")))
                .containsExactly(RecipeId.of("Recipe_LiquidFuel_C"));
    }
}
