package com.satisfactorycopilot.application.catalog;

import com.satisfactorycopilot.application.FixtureCatalog;
import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.Item;
import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.domain.Rate;
import com.satisfactorycopilot.domain.Recipe;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CatalogQueriesTest {

    private static final Map<ItemId, String> ENGLISH = Map.of(
            ItemId.of("Desc_LiquidOil_C"), "Crude Oil",
            ItemId.of("Desc_HeavyOilResidue_C"), "Heavy Oil Residue",
            ItemId.of("Desc_Rubber_C"), "Rubber",
            ItemId.of("Desc_Plastic_C"), "Plastic");

    private final CatalogQueries queries = new CatalogQueries(FixtureCatalog.catalogSource(), ENGLISH);

    private List<String> names(String query) {
        return queries.searchItems(query, 20).stream().map(m -> m.item().name()).toList();
    }

    @Test
    void search_ignores_accents_and_case() {
        assertThat(names("PETROLE")).containsExactly("Pétrole brut", "Résidus de pétrole lourd");
    }

    @Test
    void search_also_matches_the_english_name_and_the_id() {
        assertThat(names("rubber")).containsExactly("Caoutchouc");
        assertThat(names("liquidfuel")).containsExactly("Carburant");
    }

    @Test
    void an_exact_name_comes_first_then_word_starts_then_substrings() {
        assertThat(names("plastique")).first().isEqualTo("Plastique");
        // « Rubber » commence par « ru » ; « Pétrole brut » ne le contient qu'au milieu d'un mot.
        assertThat(names("ru")).containsExactly("Caoutchouc", "Pétrole brut");
    }

    @Test
    void a_match_carries_the_english_name_when_known() {
        CatalogQueries.ItemMatch match = queries.searchItems("caoutchouc", 20).getFirst();

        assertThat(match.englishName()).isEqualTo("Rubber");
        assertThat(match.limitable()).isFalse();
        assertThat(queries.searchItems("petrole brut", 20).getFirst().limitable()).isTrue();
    }

    @Test
    void without_english_names_the_localized_name_stands_in() {
        CatalogQueries french = new CatalogQueries(FixtureCatalog.catalogSource(), Map.of());

        assertThat(french.searchItems("eau", 20).getFirst().englishName()).isEqualTo("Eau");
    }

    @Test
    void the_limit_caps_the_number_of_matches() {
        assertThat(queries.searchItems("petrole", 1)).hasSize(1);
    }

    @Test
    void no_match_is_an_empty_list() {
        assertThat(queries.searchItems("zzz", 20)).isEmpty();
    }

    @Test
    void a_query_needs_two_letters_or_digits_and_a_limit_between_1_and_50() {
        assertThatThrownBy(() -> queries.searchItems(" é ", 20))
                .isInstanceOf(InvalidCatalogQueryException.class)
                .hasMessage("query : doit contenir au moins 2 lettres ou chiffres, reçu « é »");
        assertThatThrownBy(() -> queries.searchItems(null, 20))
                .isInstanceOf(InvalidCatalogQueryException.class)
                .hasMessage("query : est obligatoire");
        assertThatThrownBy(() -> queries.searchItems("petrole", 51))
                .isInstanceOf(InvalidCatalogQueryException.class)
                .hasMessage("limit : doit être un entier entre 1 et 50, reçu 51");
    }

    @Test
    void normalize_folds_letters_without_unicode_decomposition() {
        assertThat(CatalogQueries.normalize(" Große Œuf Ølstrøm Łódź ÆĐÞı ẞ ")).isEqualTo("grosse oeuf olstrom lodz aedthi ss");
    }

    @Test
    void normalize_folds_full_width_forms_ligatures_and_superscripts() {
        assertThat(CatalogQueries.normalize("ｐｅｔｒｏｌｅ ﬁ ²")).isEqualTo("petrole fi 2");
        assertThat(names("ｐｅｔｒｏｌｅ")).contains("Pétrole brut");
    }

    @Test
    void search_finds_an_item_typed_with_folded_letters() {
        assertThat(names("pÉtrØle brut")).containsExactly("Pétrole brut");
    }

    @Test
    void a_query_of_separators_or_symbols_only_is_refused() {
        assertThatThrownBy(() -> queries.searchItems("--", 20))
                .isInstanceOf(InvalidCatalogQueryException.class)
                .hasMessage("query : doit contenir au moins 2 lettres ou chiffres, reçu « -- »");
        assertThatThrownBy(() -> queries.searchItems("😀", 20))
                .isInstanceOf(InvalidCatalogQueryException.class)
                .hasMessage("query : doit contenir au moins 2 lettres ou chiffres, reçu « 😀 »");
        assertThatThrownBy(() -> queries.searchItems("a-", 20))
                .isInstanceOf(InvalidCatalogQueryException.class)
                .hasMessage("query : doit contenir au moins 2 lettres ou chiffres, reçu « a- »");
    }

    @Test
    void a_query_of_combining_marks_only_is_refused() {
        assertThatThrownBy(() -> queries.searchItems("́́", 20))
                .isInstanceOf(InvalidCatalogQueryException.class)
                .hasMessageStartingWith("query : doit contenir au moins 2 lettres ou chiffres");
    }

    @Test
    void numbers_count_as_in_word_splitting_superscripts_included() {
        assertThat(queries.searchItems("²²", 20)).isEmpty();
    }

    @Test
    void a_single_sharp_s_counts_as_two_letters_once_folded() {
        assertThat(queries.searchItems("ß", 20)).isEmpty();
    }

    @Test
    void a_query_of_one_letter_and_one_digit_is_accepted() {
        assertThat(queries.searchItems("é1", 20)).isEmpty();
    }

    @Test
    void items_are_sorted_by_localized_name() {
        assertThat(queries.items()).extracting(Item::name).containsSubsequence("Caoutchouc", "Carburant", "Eau");
    }

    @Test
    void alternates_can_be_filtered_on_one_of_their_products() {
        assertThat(queries.alternateRecipes(null)).extracting(Recipe::name)
                .containsExactly("Plastique recyclé (alternative)");
        assertThat(queries.alternateRecipes("Desc_Plastic_C")).extracting(Recipe::name)
                .containsExactly("Plastique recyclé (alternative)");
        assertThat(queries.alternateRecipes("Desc_Rubber_C")).isEmpty();
    }

    @Test
    void filtering_alternates_on_an_unknown_item_is_an_error() {
        assertThatThrownBy(() -> queries.alternateRecipes("Desc_Inconnu_C"))
                .isInstanceOf(InvalidCatalogQueryException.class)
                .hasMessage("itemId : item inconnu : Desc_Inconnu_C");
    }

    @Test
    void resources_lists_the_free_sources_in_catalog_order_with_their_map_maximum() {
        List<CatalogQueries.Resource> resources = queries.resources();

        assertThat(resources).extracting(r -> r.item().id())
                .containsExactlyElementsOf(FixtureCatalog.catalogSource().catalog().freeSources().stream()
                        .map(Item::id).toList());
        assertThat(resources).filteredOn(r -> r.item().id().equals(ItemId.of("Desc_LiquidOil_C")))
                .singleElement()
                .satisfies(r -> assertThat(r.mapMaximum().perMinute()).isEqualTo(12600.0));
    }

    @Test
    void mam_research_is_grouped_by_tree_in_table_order_without_empty_trees() {
        List<CatalogQueries.MamTreeResearch> trees = queries.mamResearch();

        // Soufre avant Mycélium (ordre de la table) ; Catérium absent : sa recherche ne débloque qu'un équipement.
        assertThat(trees).extracting(CatalogQueries.MamTreeResearch::tree)
                .containsExactly(MamTree.SULFUR, MamTree.MYCELIA);
        assertThat(trees.getFirst().researches()).singleElement().satisfies(research -> {
            assertThat(research.schematic().id().value()).isEqualTo("Research_Sulfur_LiquidFuel_C");
            assertThat(research.schematic().name()).isEqualTo("Carburant liquide");
            assertThat(research.recipes()).extracting(Recipe::name).containsExactly("Carburant");
        });
        assertThat(trees.get(1).researches()).singleElement()
                .satisfies(research -> assertThat(research.recipes()).extracting(Recipe::name)
                        .containsExactly("Carburant résiduel (alternative)", "Plastique recyclé (alternative)"));
    }

    @Test
    void the_tree_name_follows_the_language_of_the_catalog() {
        CatalogSource french = FixtureCatalog.catalogSource();
        CatalogSource english = new CatalogSource() {
            @Override
            public GameCatalog catalog() {
                return french.catalog();
            }

            @Override
            public Map<ItemId, Rate> mapMaxima() {
                return french.mapMaxima();
            }

            @Override
            public Locale locale() {
                return Locale.forLanguageTag("en-US");
            }
        };

        assertThat(queries.mamResearch().getFirst().name()).isEqualTo("Soufre");
        assertThat(new CatalogQueries(english, ENGLISH).mamResearch().getFirst().name()).isEqualTo("Sulfur");
    }

    @Test
    void a_mam_only_recipe_named_alternate_is_not_in_the_alternates() {
        assertThat(queries.alternateRecipes(null)).extracting(r -> r.id().value())
                .doesNotContain("Recipe_Alternate_ResidualFuel_C");
    }
}
