package com.satisfactorycopilot.domain;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

/** Progression du joueur (étape 3, T1a) : fermeture sur les accords, schematics de démarrage, recettes disponibles. */
class ProgressionTest {

    static final MachineId M = MachineId.of("Build_M_C");
    static final ItemId A = ItemId.of("Desc_A_C");
    static final ItemId B = ItemId.of("Desc_B_C");

    /** Construit un catalogue cohérent : chaque schematic débloque ses recettes, la provenance est déduite. */
    static final class CatalogBuilder {
        private final Map<SchematicId, Schematic> schematics = new LinkedHashMap<>();

        CatalogBuilder schematic(String id, SchematicType type, int tier, boolean event, List<String> recipes, String... grants) {
            schematics.put(SchematicId.of(id), new Schematic(SchematicId.of(id), id, type, tier,
                    recipes.stream().map(RecipeId::of).collect(Collectors.toSet()),
                    Set.of(grants).stream().map(SchematicId::of).collect(Collectors.toSet()), event, false));
            return this;
        }

        /** Schematic de démarrage : drapeau posé par l'adaptateur (réel : {@code Schematic_StartingRecipes_C}). */
        CatalogBuilder starting(String id, List<String> recipes) {
            schematics.put(SchematicId.of(id), new Schematic(SchematicId.of(id), id, SchematicType.CUSTOM, 0,
                    recipes.stream().map(RecipeId::of).collect(Collectors.toSet()), Set.of(), false, true));
            return this;
        }

        GameCatalog build() {
            Map<RecipeId, Set<SchematicId>> unlockedBy = new LinkedHashMap<>();
            schematics.values().forEach(s -> s.unlockedRecipes().forEach(r ->
                    unlockedBy.computeIfAbsent(r, k -> new java.util.LinkedHashSet<>()).add(s.id())));
            List<Recipe> recipes = new ArrayList<>();
            unlockedBy.keySet().stream().sorted(java.util.Comparator.comparing(RecipeId::value)).forEach(id ->
                    recipes.add(new Recipe(id, id.value(), M, 2, List.of(new ItemAmount(A, 1)), List.of(new ItemAmount(B, 1)),
                            false, unlockedBy.get(id), new PowerRange(4, 4), false)));
            return new GameCatalog(List.of(new Item(A, "A", ItemForm.SOLID, 1, true, true), new Item(B, "B", ItemForm.SOLID, 1, false, true)),
                    List.of(new Machine(M, "M", 4)), recipes, schematics.values());
        }
    }

    static List<String> ids(List<Schematic> schematics) {
        return schematics.stream().map(s -> s.id().value()).toList();
    }

    @Test
    void closes_over_granted_schematics_transitively() {
        // Réel : la milestone 9-1 accorde le schematic caché 9-1-1, qui porte les recettes du Converter.
        GameCatalog catalog = new CatalogBuilder()
                .schematic("Schematic_A_C", SchematicType.MILESTONE, 1, false, List.of("Recipe_A_C"), "Schematic_B_C")
                .schematic("Schematic_B_C", SchematicType.CUSTOM, 1, false, List.of("Recipe_B_C"), "Schematic_C_C")
                .schematic("Schematic_C_C", SchematicType.CUSTOM, 1, false, List.of("Recipe_C_C"))
                .schematic("Schematic_Other_C", SchematicType.MILESTONE, 2, false, List.of("Recipe_D_C"))
                .build();

        assertThat(ids(catalog.closure(Progression.of(SchematicId.of("Schematic_A_C")))))
                .containsExactly("Schematic_A_C", "Schematic_B_C", "Schematic_C_C");
    }

    @Test
    void terminates_on_a_grant_cycle() {
        // Aucun cycle dans les données réelles du 2026-11-21, mais rien ne l'interdit.
        GameCatalog catalog = new CatalogBuilder()
                .schematic("Schematic_A_C", SchematicType.MILESTONE, 1, false, List.of("Recipe_A_C"), "Schematic_B_C")
                .schematic("Schematic_B_C", SchematicType.MILESTONE, 1, false, List.of("Recipe_B_C"), "Schematic_A_C")
                .build();

        assertThat(ids(catalog.closure(Progression.of(SchematicId.of("Schematic_A_C")))))
                .containsExactly("Schematic_A_C", "Schematic_B_C");
    }

    @Test
    void starting_schematics_are_those_flagged_starting() {
        // L'adaptateur pose le drapeau (réel : Schematic_StartingRecipes_C, lingot, plaque et tige de fer) ; le
        // domaine n'infère rien : un CUSTOM non accordé et sans événement n'est pas pour autant de démarrage.
        GameCatalog catalog = new CatalogBuilder()
                .starting("Schematic_Start_C", List.of("Recipe_A_C"))
                .schematic("Schematic_Shop_C", SchematicType.CUSTOM, 0, false, List.of("Recipe_B_C"))
                .build();

        assertThat(ids(catalog.startingSchematics())).containsExactly("Schematic_Start_C");
    }

    @Test
    void the_closure_always_includes_the_starting_schematics() {
        GameCatalog catalog = new CatalogBuilder()
                .starting("Schematic_Start_C", List.of("Recipe_A_C"))
                .schematic("Schematic_Milestone_C", SchematicType.MILESTONE, 1, false, List.of("Recipe_B_C"))
                .build();

        assertThat(ids(catalog.closure(Progression.of()))).containsExactly("Schematic_Start_C");
    }

    @Test
    void available_recipes_are_those_unlocked_by_a_schematic_of_the_closure() {
        // Recipe_Shared_C est débloquée par deux schematics, dont un seul est dans la fermeture.
        GameCatalog catalog = new CatalogBuilder()
                .schematic("Schematic_In_C", SchematicType.MILESTONE, 1, false, List.of("Recipe_In_C", "Recipe_Shared_C"))
                .schematic("Schematic_Out_C", SchematicType.MILESTONE, 2, false, List.of("Recipe_Out_C", "Recipe_Shared_C"))
                .build();

        assertThat(catalog.availableRecipes(Progression.of(SchematicId.of("Schematic_In_C"))))
                .extracting(r -> r.id().value()).containsExactlyInAnyOrder("Recipe_In_C", "Recipe_Shared_C");
    }

    @Test
    void closure_and_available_recipes_follow_the_catalog_order() {
        // R-03 : l'ordre ne doit dépendre ni de la Progression (Set.copyOf) ni des ensembles portés par les records.
        CatalogBuilder builder = new CatalogBuilder();
        List<String> granted = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            builder.schematic("Schematic_" + (char) ('a' + i % 26) + i + "_C", SchematicType.CUSTOM, 0, false,
                    List.of("Recipe_" + i + "_C"));
            granted.add("Schematic_" + (char) ('a' + i % 26) + i + "_C");
        }
        builder.schematic("Schematic_Root_C", SchematicType.MILESTONE, 1, false, List.of("Recipe_Root_C"),
                granted.toArray(String[]::new));
        GameCatalog catalog = builder.build();
        Progression progression = Progression.of(SchematicId.of("Schematic_Root_C"));

        assertThat(catalog.closure(progression)).containsExactlyElementsOf(catalog.schematics());
        assertThat(catalog.availableRecipes(progression)).containsExactlyElementsOf(catalog.recipes());
    }

    @Test
    void up_to_tier_takes_milestones_up_to_the_tier_and_tutorials_but_never_events() {
        GameCatalog catalog = new CatalogBuilder()
                .schematic("Schematic_Tuto_C", SchematicType.TUTORIAL, 0, false, List.of("Recipe_T_C"))
                .schematic("Schematic_1-1_C", SchematicType.MILESTONE, 1, false, List.of("Recipe_1_C"))
                .schematic("Schematic_2-1_C", SchematicType.MILESTONE, 2, false, List.of("Recipe_2_C"))
                .schematic("Schematic_3-1_C", SchematicType.MILESTONE, 3, false, List.of("Recipe_3_C"))
                .schematic("Schematic_Ficsmas_C", SchematicType.MILESTONE, 1, true, List.of("Recipe_F_C"))
                .schematic("Schematic_Alt_C", SchematicType.ALTERNATE, 0, false, List.of())
                .build();

        assertThat(Progression.upToTier(catalog, 2).unlocked()).extracting(SchematicId::value)
                .containsExactlyInAnyOrder("Schematic_Tuto_C", "Schematic_1-1_C", "Schematic_2-1_C");
    }

    @Test
    void up_to_tier_rejects_a_negative_tier() {
        GameCatalog catalog = new CatalogBuilder()
                .schematic("Schematic_1-1_C", SchematicType.MILESTONE, 1, false, List.of("Recipe_1_C"))
                .build();

        assertThatIllegalArgumentException().isThrownBy(() -> Progression.upToTier(catalog, -1))
                .withMessageContaining("-1");
    }

    @Test
    void of_accepts_duplicates() {
        // Revue de T1 : Set.of levait « duplicate element », un message trompeur pour un appelant.
        SchematicId a = SchematicId.of("Schematic_A_C");

        assertThat(Progression.of(a, a).unlocked()).containsExactly(a);
    }

    @Test
    void rejects_an_unknown_schematic_in_the_progression() {
        GameCatalog catalog = new CatalogBuilder()
                .schematic("Schematic_A_C", SchematicType.MILESTONE, 1, false, List.of("Recipe_A_C"))
                .build();

        assertThatIllegalArgumentException()
                .isThrownBy(() -> catalog.closure(Progression.of(SchematicId.of("Schematic_Ghost_C"))))
                .withMessageContaining("Schematic_Ghost_C");
    }
}
