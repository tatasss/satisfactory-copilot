package com.satisfactorycopilot.application.assistant;

/** Reçoit le texte d'une réponse au fil de l'eau. */
@FunctionalInterface
public interface ModelListener {

    /** Un morceau de texte, dans l'ordre. */
    void text(String delta);

    /** Un nouveau bloc de texte commence dans la réponse du modèle : deux blocs ne doivent pas arriver collés. */
    default void textBlockStart() {
    }

    /**
     * Le flux du modèle est vivant sans texte à montrer (réflexion, arguments d'outil, {@code ping}) : l'appelant peut
     * garder sa connexion ouverte et s'apercevoir du départ du client, en levant une exception qui ferme le flux.
     */
    default void alive() {
    }
}
