package com.satisfactorycopilot.app.assistant;

import com.satisfactorycopilot.app.api.dto.AssistantEvents;
import com.satisfactorycopilot.app.api.dto.AssistantEvents.ErrorEvent;
import com.satisfactorycopilot.application.assistant.AssistantListener;
import com.satisfactorycopilot.application.assistant.ModelReply;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Duration;
import java.util.function.LongSupplier;

/**
 * Envoie la réponse de l'assistant au client en événements SSE (D-138). Appelé depuis le fil virtuel de la réponse.
 * {@link #cancelled()} devient vrai dès qu'un envoi échoue (client parti) ou que l'émetteur est terminé (fin, délai,
 * erreur) : la boucle de la réponse s'arrête alors (D-136). Au délai de l'émetteur, un événement {@code error}
 * « injoignable » précède la fin du flux. Pendant une longue réflexion du modèle, {@link #alive()} envoie un
 * commentaire SSE au plus toutes les 5 s, pour que le départ du client soit vu.
 */
final class SseAssistantListener implements AssistantListener {

    private static final Logger LOG = LoggerFactory.getLogger(SseAssistantListener.class);

    /** Le client est parti pendant le flux du modèle : l'exception ferme ce flux, pour ne pas payer la suite. */
    static final class ClientGoneException extends RuntimeException {
        ClientGoneException() {
            super("client parti", null, false, false);
        }
    }

    /** Silence maximal avant un commentaire SSE : sous les délais des proxys, et assez rare pour ne rien coûter. */
    private static final long KEEP_ALIVE_NANOS = Duration.ofSeconds(5).toNanos();

    private final SseEmitter emitter;
    private final LongSupplier nanos;
    private volatile boolean closed;
    private volatile long lastSend;
    private volatile ModelReply.Usage failedUsage;

    SseAssistantListener(SseEmitter emitter) {
        this(emitter, System::nanoTime);
    }

    SseAssistantListener(SseEmitter emitter, LongSupplier nanos) {
        this.emitter = emitter;
        this.nanos = nanos;
        this.lastSend = nanos.getAsLong();
        emitter.onCompletion(() -> closed = true);
        emitter.onTimeout(this::timedOut);
        emitter.onError(error -> closed = true);
    }

    /** Une fin de flux sans {@code done} ni {@code error} est, pour le front, une réponse interrompue. */
    private void timedOut() {
        if (closed) {
            return;
        }
        error(AssistantErrors.unreachable());
        closed = true;
        emitter.complete();
    }

    @Override
    public void text(String delta) {
        if (!send("text", new AssistantEvents.TextEvent(delta))) {
            throw new ClientGoneException();
        }
    }

    @Override
    public void alive() {
        if (closed || (nanos.getAsLong() - lastSend >= KEEP_ALIVE_NANOS && !sendEvent("keep-alive",
                SseEmitter.event().comment("")))) {
            throw new ClientGoneException();
        }
    }

    @Override
    public void tool(String name, String label) {
        send("tool", new AssistantEvents.ToolEvent(name, label));
    }

    @Override
    public void done(Done done) {
        send("done", new AssistantEvents.DoneEvent(done.model(), usageDto(done.usage()), done.toolCalls(),
                done.stop().name()));
    }

    @Override
    public void failed(ModelReply.Usage usage) {
        failedUsage = usage;
    }

    /** L'événement {@code error}, avec l'usage des appels déjà finis s'il y en a (M-2). */
    void error(ErrorEvent error) {
        ModelReply.Usage usage = failedUsage;
        send("error", usage == null || usage.equals(ModelReply.Usage.ZERO) ? error : new ErrorEvent(error.type(),
                error.title(), error.detail(), error.retryAfter(), error.retryable(), usageDto(usage)));
    }

    private static AssistantEvents.UsageDto usageDto(ModelReply.Usage usage) {
        return new AssistantEvents.UsageDto(usage.input(), usage.cacheRead(), usage.cacheWrite(), usage.output());
    }

    @Override
    public boolean cancelled() {
        return closed;
    }

    /** @return faux si le client est parti : plus rien n'est envoyé ensuite */
    private boolean send(String name, Object data) {
        return sendEvent(name, SseEmitter.event().name(name).data(data, MediaType.APPLICATION_JSON));
    }

    private boolean sendEvent(String name, SseEmitter.SseEventBuilder event) {
        if (closed) {
            return false;
        }
        try {
            emitter.send(event);
            lastSend = nanos.getAsLong();
            return true;
        } catch (IOException | IllegalStateException e) {
            closed = true;
            LOG.debug("Envoi de l'événement {} impossible, le client est parti : {}", name, e.toString());
            return false;
        }
    }
}
