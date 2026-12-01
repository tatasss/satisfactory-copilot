package com.satisfactorycopilot.application.assistant;

import java.util.List;

/**
 * La réponse complète d'un appel.
 *
 * @param blocks blocs de la réponse dans l'ordre, {@link ModelBlock.Opaque} compris
 * @param stop   raison de l'arrêt
 * @param usage  tokens de cet appel
 */
public record ModelReply(List<ModelBlock> blocks, Stop stop, Usage usage) {

    public enum Stop {
        /** Réponse finie. */
        END,
        /** Le modèle attend le résultat d'outils. */
        TOOL_USE,
        /** Plafond de sortie atteint : réponse coupée. */
        MAX_TOKENS,
        /** Le modèle a refusé de répondre. */
        REFUSAL
    }

    public ModelReply {
        blocks = List.copyOf(blocks);
    }

    /**
     * Tokens consommés.
     *
     * @param input      entrée hors cache
     * @param cacheRead  entrée lue dans le cache
     * @param cacheWrite entrée écrite dans le cache
     * @param output     sortie (réflexion comprise)
     */
    public record Usage(long input, long cacheRead, long cacheWrite, long output) {

        public static final Usage ZERO = new Usage(0, 0, 0, 0);

        public Usage plus(Usage other) {
            return new Usage(input + other.input, cacheRead + other.cacheRead, cacheWrite + other.cacheWrite,
                    output + other.output);
        }
    }
}
