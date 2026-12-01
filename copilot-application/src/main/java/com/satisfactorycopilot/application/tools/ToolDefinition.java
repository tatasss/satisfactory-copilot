package com.satisfactorycopilot.application.tools;

import java.util.Map;
import java.util.function.Function;

/**
 * Un outil du copilote, indépendant du protocole qui l'expose (D-129) : chaque adaptateur (MCP, assistant) le traduit
 * dans le format de son client. Tous les outils sont en lecture seule et idempotents : ils ne changent rien hors de
 * l'appel, et un client peut les appeler sans confirmation.
 *
 * @param name         nom de l'outil vu par le modèle ({@code plan_production}…)
 * @param title        titre lisible, en anglais
 * @param description  description pour le modèle, en anglais, mieux suivi par les modèles (D-62)
 * @param inputSchema  schéma JSON des arguments : il décrit l'outil au modèle, la validation est celle de l'outil
 * @param outputSchema schéma JSON du résultat structuré
 * @param handler      l'outil : arguments JSON (objet lu) → résultat ou erreur en français
 */
public record ToolDefinition(String name, String title, String description, String inputSchema, String outputSchema,
                             Function<Map<String, Object>, ToolOutcome> handler) {
}
