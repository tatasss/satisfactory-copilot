package com.satisfactorycopilot.app.assistant;

import com.satisfactorycopilot.app.api.dto.AssistantEvents;
import com.satisfactorycopilot.app.api.dto.AssistantEvents.ErrorEvent;
import com.satisfactorycopilot.application.assistant.AssistantListener;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;

/**
 * Envoie la réponse de l'assistant au client en événements SSE (D-138). Appelé depuis le fil virtuel de la réponse.
 * {@link #cancelled()} devient vrai dès qu'un envoi échoue (client parti) ou que l'émetteur est terminé (fin, délai,
 * erreur) : la boucle de la réponse s'arrête alors (D-136).
 */
final class SseAssistantListener implements AssistantListener {

    private static final Logger LOG = LoggerFactory.getLogger(SseAssistantListener.class);

    /** Le client est parti pendant le flux du modèle : l'exception ferme ce flux, pour ne pas payer la suite. */
    static final class ClientGoneException extends RuntimeException {
        ClientGoneException() {
            super("client parti", null, false, false);
        }
    }

    private final SseEmitter emitter;
    private volatile boolean closed;

    SseAssistantListener(SseEmitter emitter) {
        this.emitter = emitter;
        emitter.onCompletion(() -> closed = true);
        emitter.onTimeout(() -> closed = true);
        emitter.onError(error -> closed = true);
    }

    @Override
    public void text(String delta) {
        if (!send("text", new AssistantEvents.TextEvent(delta))) {
            throw new ClientGoneException();
        }
    }

    @Override
    public void tool(String name, String label) {
        send("tool", new AssistantEvents.ToolEvent(name, label));
    }

    @Override
    public void done(Done done) {
        var usage = done.usage();
        send("done", new AssistantEvents.DoneEvent(done.model(), new AssistantEvents.UsageDto(usage.input(),
                usage.cacheRead(), usage.cacheWrite(), usage.output()), done.toolCalls(), done.stop().name()));
    }

    void error(ErrorEvent error) {
        send("error", error);
    }

    @Override
    public boolean cancelled() {
        return closed;
    }

    /** @return faux si le client est parti : plus rien n'est envoyé ensuite */
    private boolean send(String name, Object data) {
        if (closed) {
            return false;
        }
        try {
            emitter.send(SseEmitter.event().name(name).data(data, MediaType.APPLICATION_JSON));
            return true;
        } catch (IOException | IllegalStateException e) {
            closed = true;
            LOG.debug("Envoi de l'événement {} impossible, le client est parti : {}", name, e.toString());
            return false;
        }
    }
}
