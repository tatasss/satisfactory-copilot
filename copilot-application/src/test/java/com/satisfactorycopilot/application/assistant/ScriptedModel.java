package com.satisfactorycopilot.application.assistant;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.function.BiFunction;

/** Faux {@link LanguageModel} : rend ses réponses dans l'ordre et garde chaque requête reçue. */
final class ScriptedModel implements LanguageModel {

    private final Deque<BiFunction<ModelRequest, ModelListener, ModelReply>> script = new ArrayDeque<>();
    final List<ModelRequest> requests = new ArrayList<>();

    /** La prochaine réponse, rendue sans texte au fil de l'eau. */
    ScriptedModel then(ModelReply reply) {
        script.add((request, listener) -> reply);
        return this;
    }

    /** La prochaine réponse, dont les morceaux de texte sont d'abord envoyés à l'écouteur. */
    ScriptedModel then(List<String> deltas, ModelReply reply) {
        script.add((request, listener) -> {
            deltas.forEach(listener::text);
            return reply;
        });
        return this;
    }

    /** La prochaine réponse, dont chaque bloc de texte annonce son début à l'écouteur avant ses morceaux. */
    ScriptedModel thenBlocks(ModelReply reply, List<List<String>> blocks) {
        script.add((request, listener) -> {
            for (List<String> block : blocks) {
                listener.textBlockStart();
                block.forEach(listener::text);
            }
            return reply;
        });
        return this;
    }

    /** La prochaine réponse, après que le flux a signalé qu'il est vivant sans texte (réflexion). */
    ScriptedModel thenAlive(ModelReply reply) {
        script.add((request, listener) -> {
            listener.alive();
            return reply;
        });
        return this;
    }

    /** La prochaine réponse est une erreur du fournisseur. */
    ScriptedModel thenFail(ModelException error) {
        script.add((request, listener) -> {
            throw error;
        });
        return this;
    }

    @Override
    public ModelReply stream(ModelRequest request, ModelListener listener) {
        requests.add(request);
        if (script.isEmpty()) {
            throw new AssertionError("appel au modèle non prévu : " + requests.size());
        }
        return script.remove().apply(request, listener);
    }
}
