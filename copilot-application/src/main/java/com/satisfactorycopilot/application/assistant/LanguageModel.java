package com.satisfactorycopilot.application.assistant;

/**
 * Port vers le modèle de langage de l'assistant (D-127) : l'application ne connaît ni le fournisseur ni HTTP.
 * L'adaptateur ({@code copilot-claude}) fait un appel en flux et rend la réponse complète.
 */
public interface LanguageModel {

    /**
     * Un appel au modèle. Le texte arrive à {@code listener} au fil de l'eau ; la réponse complète est rendue à la
     * fin.
     *
     * @throws ModelException toute erreur du fournisseur, déjà classée ; jamais une exception du client HTTP
     */
    ModelReply stream(ModelRequest request, ModelListener listener);
}
