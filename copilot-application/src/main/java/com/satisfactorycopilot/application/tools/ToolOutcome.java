package com.satisfactorycopilot.application.tools;

import java.util.Map;

/**
 * Résultat d'un outil, indépendant du SDK (D-63) : un succès porte le JSON structuré et sa forme texte, une erreur
 * ({@code isError} pour le client) ne porte qu'un texte français.
 *
 * @param structured le contenu structuré, {@code null} pour une erreur
 * @param text       le même JSON sérialisé pour un succès, le message pour une erreur
 */
public record ToolOutcome(Map<String, Object> structured, String text, boolean error) {

    static ToolOutcome success(Map<String, Object> structured, String json) {
        return new ToolOutcome(structured, json, false);
    }

    static ToolOutcome failure(String message) {
        return new ToolOutcome(null, message, true);
    }
}
