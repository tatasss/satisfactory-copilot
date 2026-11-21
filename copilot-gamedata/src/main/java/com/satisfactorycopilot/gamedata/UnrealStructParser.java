package com.satisfactorycopilot.gamedata;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parse les chaînes au format de sérialisation Unreal Engine que contiennent les Docs.json.
 * <p>
 * Exemple d'entrée pour {@link #parseItemAmounts(String)} :
 * <pre>
 * ((ItemClass="/Script/Engine.BlueprintGeneratedClass'/Game/.../Desc_Cable.Desc_Cable_C'",Amount=8),(...))
 * </pre>
 */
final class UnrealStructParser {

    // Le chemin se termine par ".<ClassName>" suivi d'une apostrophe optionnelle puis du guillemet fermant.
    private static final Pattern ITEM_AMOUNT = Pattern.compile(
            "ItemClass=\"(?:[^\"]*\\.)?([A-Za-z0-9_]+)'?\"\\s*,\\s*Amount=(\\d+)(?=\\s*[,)])");

    // Volontairement plus tolérant que ITEM_AMOUNT : une variante de format doit être comptée, donc détectée.
    private static final Pattern ITEM_CLASS_KEY = Pattern.compile("ItemClass\\s*=");

    private static final Pattern QUOTED = Pattern.compile("\"([^\"]*)\"");

    /** Chaîne vide, blanche ou liste vide {@code ()}. */
    private static final Pattern EMPTY_LIST = Pattern.compile("[\\s()]*");

    private UnrealStructParser() {
    }

    /** Parse une liste {@code ((ItemClass=...,Amount=n),...)}. Une chaîne vide, blanche ou {@code ()} donne une liste vide. */
    static List<RawItemAmount> parseItemAmounts(String raw) {
        if (raw == null || EMPTY_LIST.matcher(raw).matches()) {
            return List.of();
        }
        List<RawItemAmount> result = new ArrayList<>();
        Matcher matcher = ITEM_AMOUNT.matcher(raw);
        while (matcher.find()) {
            result.add(new RawItemAmount(matcher.group(1), parseAmount(matcher.group(2))));
        }
        // Garde-fou : si le format change (patch du jeu), on préfère échouer bruyamment
        // plutôt que perdre silencieusement des ingrédients.
        long expected = ITEM_CLASS_KEY.matcher(raw).results().count();
        if (expected == 0) {
            // Contenu non vide sans aucune clé ItemClass (ex. "None", clé renommée) : même garde-fou que parseClassNames.
            throw new GameDataFormatException("No item amount found in: " + raw);
        }
        if (expected != result.size()) {
            throw new GameDataFormatException(
                    "Parsed " + result.size() + " of " + expected + " item amounts in: " + raw);
        }
        return List.copyOf(result);
    }

    private static long parseAmount(String digits) {
        try {
            return Long.parseLong(digits);
        } catch (NumberFormatException e) {
            throw new GameDataFormatException("Amount out of range: " + digits, e);
        }
    }

    /**
     * Extrait les noms de classe d'une liste de chemins, par ex. {@code mProducedIn} :
     * {@code ("/Game/.../Build_OilRefinery.Build_OilRefinery_C","/Script/FactoryGame.FGBuildableAutomatedWorkBench")}
     * donne {@code [Build_OilRefinery_C, FGBuildableAutomatedWorkBench]}.
     */
    static List<String> parseClassNames(String raw) {
        if (raw == null || EMPTY_LIST.matcher(raw).matches()) {
            return List.of();
        }
        List<String> names = QUOTED.matcher(raw).results()
                .map(m -> m.group(1))
                .map(UnrealStructParser::lastSegment)
                .filter(name -> !name.isEmpty())
                .toList();
        // Même garde-fou que pour les quantités : un contenu non vide qui ne donne rien = format inconnu.
        if (names.isEmpty()) {
            throw new GameDataFormatException("No class name found in: " + raw);
        }
        return names;
    }

    private static String lastSegment(String path) {
        String trimmed = path.endsWith("'") ? path.substring(0, path.length() - 1) : path;
        return trimmed.substring(trimmed.lastIndexOf('.') + 1);
    }
}
