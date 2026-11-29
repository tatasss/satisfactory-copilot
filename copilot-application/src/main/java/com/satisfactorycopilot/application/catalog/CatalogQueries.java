package com.satisfactorycopilot.application.catalog;

import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.Item;
import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.domain.Rate;
import com.satisfactorycopilot.domain.Recipe;
import com.satisfactorycopilot.domain.Schematic;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Lectures du catalogue partagées par les adaptateurs entrants (D-23, D-59, D-64) : listes triées par nom localisé
 * ({@link NameOrder}), recherches du MAM proposées et recherche d'items par nom, dans les deux langues, ou par id.
 */
public final class CatalogQueries {

    public static final int MIN_QUERY_LENGTH = 2;
    public static final int MAX_LIMIT = 50;

    private static final Pattern DIACRITICS = Pattern.compile("\\p{M}+");
    private static final Pattern WORD_SEPARATORS = Pattern.compile("[^\\p{L}\\p{N}]+");
    /**
     * Lettres latines sans décomposition Unicode (D-111), que NFD ne ramène pas à une lettre de base : repliées une à
     * une, après la mise en minuscules (ẞ devient ß, Œ devient œ…).
     */
    private static final Map<String, String> FOLDED_LETTERS = Map.of(
            "ß", "ss", "æ", "ae", "œ", "oe", "ø", "o", "ł", "l", "đ", "d", "ð", "d", "þ", "th", "ı", "i");

    private final CatalogSource source;
    private final Map<ItemId, String> englishNames;

    /**
     * @param englishNames noms anglais des items, quand la langue du catalogue n'est pas l'anglais ; un item absent
     *                     prend son nom localisé
     */
    public CatalogQueries(CatalogSource source, Map<ItemId, String> englishNames) {
        this.source = source;
        this.englishNames = Map.copyOf(englishNames);
    }

    /** Lectures sans noms anglais : celles du REST, qui ne cherche pas (D-23). */
    public CatalogQueries(CatalogSource source) {
        this(source, Map.of());
    }

    /**
     * Un item trouvé.
     *
     * @param englishName son nom anglais (le nom localisé si inconnu)
     * @param limitable   vrai pour une source libre, seule ressource qu'un plafond saisi peut borner (D-08b)
     */
    public record ItemMatch(Item item, String englishName, boolean limitable) {
    }

    /**
     * Une source libre, seule ressource qu'un plafond saisi peut borner (D-08b, D-74).
     *
     * @param mapMaximum débit maximal sur toute la carte, plafond par défaut
     */
    public record Resource(Item item, Rate mapMaximum) {
    }

    /** Les sources libres, dans l'ordre du catalogue, avec le maximum de la carte (D-74). */
    public List<Resource> resources() {
        Map<ItemId, Rate> maxima = source.mapMaxima();
        return source.catalog().freeSources().stream()
                .map(item -> new Resource(item, maxima.get(item.id())))
                .toList();
    }

    /**
     * Une recherche du MAM proposée (D-95).
     *
     * @param recipes les recettes qu'elle rend utilisables, schematics accordés compris ({@link MamTree#recipes}),
     *                triées par nom puis par id
     */
    public record MamResearch(Schematic schematic, List<Recipe> recipes) {
    }

    /**
     * Un arbre du MAM et ses recherches proposées, triées par nom puis par id.
     *
     * @param name le nom de l'arbre dans la langue du catalogue ({@link MamTree#label})
     */
    public record MamTreeResearch(MamTree tree, String name, List<MamResearch> researches) {
    }

    /** Les recherches du MAM proposées, groupées par arbre dans l'ordre de {@link MamTree}, sans arbre vide (D-96). */
    public List<MamTreeResearch> mamResearch() {
        GameCatalog catalog = source.catalog();
        Comparator<Recipe> recipeOrder = NameOrder.of(source.locale(), Recipe::name, r -> r.id().value());
        Map<MamTree, List<Schematic>> byTree = new EnumMap<>(MamTree.class);
        catalog.schematics().stream().filter(s -> MamTree.offered(catalog, s))
                .sorted(NameOrder.of(source.locale(), Schematic::name, s -> s.id().value()))
                .forEach(s -> byTree.computeIfAbsent(MamTree.of(s.id()), tree -> new ArrayList<>()).add(s));
        return byTree.entrySet().stream()
                .map(entry -> new MamTreeResearch(entry.getKey(), entry.getKey().label(source.locale()),
                        entry.getValue().stream()
                                .map(s -> new MamResearch(s, MamTree.recipes(catalog, s).stream()
                                        .map(id -> catalog.recipe(id).orElseThrow()).sorted(recipeOrder).toList()))
                                .toList()))
                .toList();
    }

    /** Tous les items, ressources brutes comprises, triés par nom puis par id. */
    public List<Item> items() {
        return source.catalog().items().stream().sorted(byName()).toList();
    }

    /**
     * Les recettes alternatives, triées par nom puis par id.
     *
     * @param productId {@code null} pour toutes, sinon seulement celles qui produisent cet item
     * @throws InvalidCatalogQueryException si l'item est inconnu
     */
    public List<Recipe> alternateRecipes(String productId) {
        GameCatalog catalog = source.catalog();
        Stream<Recipe> alternates = catalog.recipes().stream().filter(Recipe::alternate);
        if (productId != null) {
            if (productId.isBlank() || catalog.item(ItemId.of(productId)).isEmpty()) {
                throw new InvalidCatalogQueryException("itemId", "item inconnu : " + productId);
            }
            ItemId product = ItemId.of(productId);
            alternates = alternates.filter(r -> r.productRates().stream().anyMatch(p -> p.item().equals(product)));
        }
        return alternates.sorted(NameOrder.of(source.locale(), Recipe::name, r -> r.id().value())).toList();
    }

    /**
     * Cherche des items par nom localisé, nom anglais ou id, accents et casse ignorés. Les correspondances exactes
     * viennent d'abord, puis celles en début de mot, puis le reste ; à égalité, par nom.
     *
     * @throws InvalidCatalogQueryException si la recherche compte moins de {@value #MIN_QUERY_LENGTH} lettres ou chiffres (après repli) ou si
     *                                      {@code limit} sort de [1, {@value #MAX_LIMIT}]
     */
    public List<ItemMatch> searchItems(String query, int limit) {
        if (query == null) {
            throw new InvalidCatalogQueryException("query", "est obligatoire");
        }
        String needle = normalize(query);
        // Des points de code, pas des unités UTF-16, et seulement des lettres ou chiffres : « -- » ou un emoji ne
        // désignent rien (D-111).
        if (needle.codePoints().filter(CatalogQueries::isLetterOrNumber).count() < MIN_QUERY_LENGTH) {
            throw new InvalidCatalogQueryException("query", "doit contenir au moins " + MIN_QUERY_LENGTH
                    + " lettres ou chiffres, reçu « " + query.strip() + " »");
        }
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new InvalidCatalogQueryException("limit",
                    "doit être un entier entre 1 et " + MAX_LIMIT + ", reçu " + limit);
        }
        Set<ItemId> free = source.catalog().freeSources().stream().map(Item::id).collect(Collectors.toSet());
        Comparator<Item> byName = byName();
        return source.catalog().items().stream()
                .map(item -> new Scored(item, rank(item, needle)))
                .filter(scored -> scored.rank() < NO_MATCH)
                .sorted(Comparator.comparingInt(Scored::rank).thenComparing(Scored::item, byName))
                .limit(limit)
                .map(scored -> new ItemMatch(scored.item(), englishName(scored.item()),
                        free.contains(scored.item().id())))
                .toList();
    }

    private static final int EXACT = 0;
    private static final int WORD_START = 1;
    private static final int SUBSTRING = 2;
    private static final int NO_MATCH = 3;

    private record Scored(Item item, int rank) {
    }

    private int rank(Item item, String needle) {
        int best = NO_MATCH;
        for (String text : List.of(item.name(), englishName(item), item.id().value())) {
            String haystack = normalize(text);
            if (haystack.equals(needle)) {
                return EXACT;
            }
            if (Stream.of(WORD_SEPARATORS.split(haystack)).anyMatch(word -> word.startsWith(needle))
                    || haystack.startsWith(needle)) {
                best = Math.min(best, WORD_START);
            } else if (haystack.contains(needle)) {
                best = Math.min(best, SUBSTRING);
            }
        }
        return best;
    }

    private String englishName(Item item) {
        return Objects.requireNonNullElse(englishNames.get(item.id()), item.name());
    }

    /** Lettre ou nombre au sens de {@code \p{L}} et {@code \p{N}}, comme les mots de {@link #WORD_SEPARATORS}. */
    private static boolean isLetterOrNumber(int codePoint) {
        return Character.isLetter(codePoint) || switch (Character.getType(codePoint)) {
            case Character.DECIMAL_DIGIT_NUMBER, Character.LETTER_NUMBER, Character.OTHER_NUMBER -> true;
            default -> false;
        };
    }

    /**
     * Sans accents (NFKD puis marques retirées : pleine chasse, ligatures et exposants aussi), en minuscules, lettres sans décomposition repliées (« ß » en « ss »,
     * « œ » en « oe », D-111), espaces de bord retirés.
     */
    static String normalize(String text) {
        String decomposed = Normalizer.normalize(text, Normalizer.Form.NFKD);
        String lower = DIACRITICS.matcher(decomposed).replaceAll("").toLowerCase(Locale.ROOT);
        StringBuilder folded = new StringBuilder(lower.length());
        lower.codePoints().forEach(codePoint -> {
            String letter = Character.toString(codePoint);
            folded.append(FOLDED_LETTERS.getOrDefault(letter, letter));
        });
        return folded.toString().strip();
    }

    private Comparator<Item> byName() {
        return NameOrder.of(source.locale(), Item::name, item -> item.id().value());
    }
}
