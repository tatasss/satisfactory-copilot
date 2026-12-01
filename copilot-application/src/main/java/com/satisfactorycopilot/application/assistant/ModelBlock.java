package com.satisfactorycopilot.application.assistant;

/**
 * Un bloc d'un message échangé avec le modèle, sans dépendre du fournisseur. {@link Opaque} porte un bloc que
 * l'application ne lit pas mais renvoie tel quel dans le même tour (la réflexion du modèle et sa signature, D-133).
 */
public sealed interface ModelBlock {

    /** Texte. */
    record Text(String text) implements ModelBlock {
    }

    /**
     * Appel d'outil demandé par le modèle.
     *
     * @param id        identifiant de l'appel, à reprendre dans le résultat
     * @param name      nom de l'outil
     * @param inputJson arguments, objet JSON en texte
     */
    record ToolUse(String id, String name, String inputJson) implements ModelBlock {
    }

    /**
     * Résultat d'un appel d'outil, rendu au modèle.
     *
     * @param toolUseId identifiant de l'appel
     * @param text      résultat (JSON) ou message d'erreur
     * @param error     vrai pour une erreur de l'outil
     */
    record ToolResult(String toolUseId, String text, boolean error) implements ModelBlock {
    }

    /** Bloc du fournisseur gardé tel quel, en JSON exact, pour être rejoué sans retouche. */
    record Opaque(String rawJson) implements ModelBlock {
    }
}
