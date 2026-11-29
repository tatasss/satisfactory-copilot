package com.satisfactorycopilot.application.catalog;

import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.Progression;
import com.satisfactorycopilot.domain.RecipeId;
import com.satisfactorycopilot.domain.Schematic;
import com.satisfactorycopilot.domain.SchematicId;
import com.satisfactorycopilot.domain.SchematicType;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Arbres du MAM, dans l'ordre d'affichage (D-96). Les fichiers du jeu ne rattachent pas une recherche à son arbre :
 * l'arbre se déduit du préfixe du nom de classe, {@code Research_<Préfixe>_…}, et son nom français est écrit ici à la
 * main. Un préfixe absent de cette table range la recherche dans {@link #OTHERS}, sans échec : une mise à jour du jeu
 * qui ajoute un arbre ne casse rien.
 */
public enum MamTree {
    SULFUR("sulfur", "Soufre", "Sulfur"),
    CATERIUM("caterium", "Catérium", "Caterium"),
    QUARTZ("quartz", "Quartz", "Quartz"),
    MYCELIA("mycelia", "Mycélium", "Mycelia"),
    POWER_SLUGS("powerslugs", "Limaces de puissance", "PowerSlugs"),
    NUTRIENTS("nutrients", "Nutriments", "Nutrients"),
    ALIEN_TECHNOLOGY("alien", "Technologie alien", "Alien"),
    ALIEN_ORGANISMS("aorganisms", "Organismes aliens", "AOrganisms", "ACarapace", "AO", "AOrgans"),
    OTHERS("other", "Autres");

    private static final Pattern PREFIX = Pattern.compile("^Research_([A-Za-z]+)_");

    private final String id;
    private final String label;
    private final List<String> prefixes;

    MamTree(String id, String label, String... prefixes) {
        this.id = id;
        this.label = label;
        this.prefixes = List.of(prefixes);
    }

    /** Identifiant stable de l'arbre, celui des adaptateurs (REST, MCP). */
    public String id() {
        return id;
    }

    /** Nom français de l'arbre. */
    public String label() {
        return label;
    }

    /** L'arbre d'une recherche, d'après le préfixe de son nom de classe ; {@link #OTHERS} s'il est inconnu. */
    public static MamTree of(SchematicId research) {
        Matcher matcher = PREFIX.matcher(research.value());
        if (!matcher.find()) {
            return OTHERS;
        }
        String prefix = matcher.group(1);
        return Arrays.stream(values()).filter(tree -> tree.prefixes.contains(prefix)).findFirst().orElse(OTHERS);
    }

    /**
     * Vrai pour une recherche proposée au joueur (D-95) : du MAM, hors événement, et qui débloque au moins une
     * recette du catalogue, donc faite dans une machine de production ({@link #recipes}). Une recherche de bâtiment
     * ou d'équipement ne change aucun plan.
     */
    public static boolean offered(GameCatalog catalog, Schematic schematic) {
        return schematic.type() == SchematicType.MAM && !schematic.event() && !recipes(catalog, schematic).isEmpty();
    }

    /**
     * Les recettes qu'une recherche rend utilisables, sans ordre garanti (les appelants trient) : les siennes et celles
     * des schematics qu'elle accorde, de proche en proche (« Turbocarburant » accorde le schematic de l'alternative du
     * turbocarburant). C'est ce que le plan utilise quand elle est cochée (D-97), hors schematics de démarrage, acquis
     * sans elle ; {@code RealGameMamResearchTest} vérifie les deux chemins l'un contre l'autre.
     */
    public static Set<RecipeId> recipes(GameCatalog catalog, Schematic research) {
        Set<SchematicId> withoutIt = ids(catalog.closure(new Progression(Set.of())));
        return catalog.closure(Progression.of(research.id())).stream()
                .filter(s -> !withoutIt.contains(s.id()))
                .flatMap(s -> s.unlockedRecipes().stream())
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private static Set<SchematicId> ids(List<Schematic> schematics) {
        return schematics.stream().map(Schematic::id).collect(Collectors.toSet());
    }
}
