package com.satisfactorycopilot.application.assistant;

import java.util.List;

/**
 * Un message de la conversation envoyée au modèle.
 *
 * @param role   qui parle
 * @param blocks contenu, dans l'ordre
 */
public record ModelMessage(Role role, List<ModelBlock> blocks) {

    public enum Role { USER, ASSISTANT }

    public ModelMessage {
        blocks = List.copyOf(blocks);
    }

    public static ModelMessage user(String text) {
        return new ModelMessage(Role.USER, List.of(new ModelBlock.Text(text)));
    }

    public static ModelMessage assistant(String text) {
        return new ModelMessage(Role.ASSISTANT, List.of(new ModelBlock.Text(text)));
    }
}
