package com.satisfactorycopilot.application.assistant;

import com.satisfactorycopilot.application.factory.FactoryReport;

import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/**
 * Une question posée à l'assistant, avec tout ce qu'il faut pour y répondre : le back est sans état (D-128).
 * Les champs de saisie ({@code history}, {@code question}, {@code model}, {@code effort}) sont bruts : le cas d'usage
 * les contrôle avant tout appel.
 *
 * @param report   rapport d'usine du client
 * @param itemName nom d'un item par son id, pour le condensé ; le catalogue de l'appelant
 * @param recipeName nom d'une recette par son id, pour les alternatives du condensé ; son id si inconnue
 * @param history  échanges passés, en texte seul (D-133) ; {@code null} pour aucun
 * @param question la question
 * @param model    modèle choisi, {@code null} pour celui par défaut
 * @param effort   effort choisi, {@code null} pour celui par défaut
 */
public record AssistantQuestion(FactoryReport report, Function<String, String> itemName,
                                Function<String, String> recipeName, List<Exchange> history, String question,
                                String model, String effort) {

    public AssistantQuestion {
        Objects.requireNonNull(report, "report");
        Objects.requireNonNull(itemName, "itemName");
        Objects.requireNonNull(recipeName, "recipeName");
    }

    /** Un échange passé : la question et le texte final de la réponse. */
    public record Exchange(String question, String answer) {
    }
}
