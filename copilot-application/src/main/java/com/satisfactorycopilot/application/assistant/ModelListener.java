package com.satisfactorycopilot.application.assistant;

/** Reçoit le texte d'une réponse au fil de l'eau. */
@FunctionalInterface
public interface ModelListener {

    /** Un morceau de texte, dans l'ordre. */
    void text(String delta);
}
