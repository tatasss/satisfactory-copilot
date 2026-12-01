package com.satisfactorycopilot.app.assistant;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/** Le flux SSE de l'assistant : une erreur d'envoi ou la fin de l'émetteur arrête la boucle (D-136). */
class SseAssistantListenerTest {

    @Test
    void a_failed_send_cancels_and_closes_the_model_stream_for_text() throws Exception {
        SseEmitter emitter = mock(SseEmitter.class);
        doThrow(new IOException("client parti")).when(emitter).send(any(SseEmitter.SseEventBuilder.class));
        SseAssistantListener listener = new SseAssistantListener(emitter);

        assertThat(listener.cancelled()).isFalse();
        assertThatThrownBy(() -> listener.text("Bonjour"))
                .isInstanceOf(SseAssistantListener.ClientGoneException.class);

        assertThat(listener.cancelled()).isTrue();
    }

    @Test
    void a_failed_tool_send_cancels_without_throwing() throws Exception {
        SseEmitter emitter = mock(SseEmitter.class);
        doThrow(new IllegalStateException("terminé")).when(emitter).send(any(SseEmitter.SseEventBuilder.class));
        SseAssistantListener listener = new SseAssistantListener(emitter);

        listener.tool("plan_production", "Calcul d'un plan…");

        assertThat(listener.cancelled()).isTrue();
    }

    @Test
    void a_completed_timed_out_or_failed_emitter_cancels() {
        for (String event : new String[]{"completion", "timeout", "error"}) {
            SseEmitter emitter = mock(SseEmitter.class);
            SseAssistantListener listener = new SseAssistantListener(emitter);
            ArgumentCaptor<Runnable> runnable = ArgumentCaptor.forClass(Runnable.class);
            @SuppressWarnings("unchecked")
            ArgumentCaptor<java.util.function.Consumer<Throwable>> consumer = ArgumentCaptor.forClass(
                    java.util.function.Consumer.class);
            verify(emitter).onCompletion(runnable.capture());
            verify(emitter).onTimeout(any(Runnable.class));
            verify(emitter).onError(consumer.capture());

            switch (event) {
                case "completion" -> runnable.getValue().run();
                case "timeout" -> {
                    ArgumentCaptor<Runnable> timeout = ArgumentCaptor.forClass(Runnable.class);
                    verify(emitter).onTimeout(timeout.capture());
                    timeout.getValue().run();
                }
                default -> consumer.getValue().accept(new IOException("rompu"));
            }

            assertThat(listener.cancelled()).as(event).isTrue();
        }
    }
}
