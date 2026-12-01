package com.satisfactorycopilot.application.assistant;

import com.satisfactorycopilot.application.tools.ToolDefinition;

import java.util.List;

/**
 * Un appel au modèle (D-132, D-133).
 *
 * @param model           identifiant du modèle ({@code claude-sonnet-5-5}…)
 * @param effort          {@code low}, {@code medium}, {@code high}, {@code xhigh} ou {@code max}
 * @param maxOutputTokens plafond de sortie
 * @param system          prompt système (texte fixe et condensé), identique d'un appel à l'autre pour le cache
 * @param tools           outils déclarés, toujours les mêmes et dans le même ordre, pour le cache
 * @param toolsEnabled    faux pour le dernier appel d'une question : les outils restent déclarés mais le modèle
 *                        ne peut plus en appeler
 * @param messages        conversation
 */
public record ModelRequest(String model, String effort, int maxOutputTokens, String system,
                           List<ToolDefinition> tools, boolean toolsEnabled, List<ModelMessage> messages) {

    public ModelRequest {
        tools = List.copyOf(tools);
        messages = List.copyOf(messages);
    }
}
