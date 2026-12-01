package com.satisfactorycopilot.application.assistant;

/** Ce que l'assistant dit à son appelant pendant une réponse (D-138) : le texte, les outils, la fin. */
public interface AssistantListener extends ModelListener {

    /** Le modèle appelle un outil ; {@code label} est un texte français à montrer (« Calcul d'un plan… »). */
    void tool(String name, String label);

    /** La réponse est finie. */
    void done(Done done);

    /**
     * Le cas d'usage s'arrête sur une erreur : {@code usage} est celui des appels déjà terminés. Appelé avant que
     * l'exception ne remonte à l'adaptateur, qui peut ainsi joindre ce coût à son événement d'erreur.
     */
    default void failed(ModelReply.Usage usage) {
    }

    /** Vrai quand le client est parti : la boucle s'arrête, sans nouvel appel ni outil (D-136). */
    boolean cancelled();

    /**
     * Fin d'une réponse.
     *
     * @param model     modèle utilisé
     * @param usage     tokens de tous les appels de la question
     * @param toolCalls outils appelés
     * @param stop      {@code END}, {@code MAX_TOKENS} (réponse coupée) ou {@code REFUSAL}
     */
    record Done(String model, ModelReply.Usage usage, int toolCalls, ModelReply.Stop stop) {
    }
}
