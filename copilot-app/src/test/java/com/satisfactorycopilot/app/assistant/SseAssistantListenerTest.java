package com.satisfactorycopilot.app.assistant;

import com.satisfactorycopilot.app.api.dto.AssistantEvents.ErrorEvent;
import com.satisfactorycopilot.app.api.dto.AssistantEvents.UsageDto;
import com.satisfactorycopilot.application.assistant.ModelReply.Usage;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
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

    private static final long SECOND = 1_000_000_000L;

    private static List<Object> payloads(SseEmitter emitter) throws IOException {
        ArgumentCaptor<SseEmitter.SseEventBuilder> events = ArgumentCaptor.forClass(SseEmitter.SseEventBuilder.class);
        verify(emitter, atLeastOnce()).send(events.capture());
        return events.getAllValues().stream().flatMap(event -> event.build().stream())
                .map(data -> data.getData()).toList();
    }

    @Test
    void alive_sends_a_comment_at_most_every_five_seconds() throws Exception {
        SseEmitter emitter = mock(SseEmitter.class);
        AtomicLong clock = new AtomicLong();
        SseAssistantListener listener = new SseAssistantListener(emitter, clock::get);

        listener.alive();
        clock.set(4 * SECOND);
        listener.alive();
        verify(emitter, never()).send(any(SseEmitter.SseEventBuilder.class));

        clock.set(5 * SECOND);
        listener.alive();
        clock.set(6 * SECOND);
        listener.alive();
        verify(emitter, times(1)).send(any(SseEmitter.SseEventBuilder.class));

        clock.set(10 * SECOND);
        listener.alive();
        verify(emitter, times(2)).send(any(SseEmitter.SseEventBuilder.class));
        assertThat(payloads(emitter)).allSatisfy(data -> assertThat(data.toString()).doesNotContain("data:"))
                .anyMatch(data -> data.toString().startsWith(":"));
    }

    @Test
    void a_text_event_counts_as_activity_for_the_silence() throws Exception {
        SseEmitter emitter = mock(SseEmitter.class);
        AtomicLong clock = new AtomicLong();
        SseAssistantListener listener = new SseAssistantListener(emitter, clock::get);

        clock.set(4 * SECOND);
        listener.text("a");
        clock.set(8 * SECOND);
        listener.alive();

        verify(emitter, times(1)).send(any(SseEmitter.SseEventBuilder.class));
    }

    @Test
    void alive_signals_a_departed_client_like_text_does() throws Exception {
        SseEmitter emitter = mock(SseEmitter.class);
        doThrow(new IOException("client parti")).when(emitter).send(any(SseEmitter.SseEventBuilder.class));
        AtomicLong clock = new AtomicLong();
        SseAssistantListener listener = new SseAssistantListener(emitter, clock::get);

        clock.set(5 * SECOND);
        assertThatThrownBy(listener::alive).isInstanceOf(SseAssistantListener.ClientGoneException.class);

        assertThat(listener.cancelled()).isTrue();
        // Fermé : même sans silence à combler, le départ est signalé.
        assertThatThrownBy(listener::alive).isInstanceOf(SseAssistantListener.ClientGoneException.class);
    }

    @Test
    void the_emitter_timeout_sends_an_unreachable_error_then_completes() throws Exception {
        SseEmitter emitter = mock(SseEmitter.class);
        SseAssistantListener listener = new SseAssistantListener(emitter);
        ArgumentCaptor<Runnable> timeout = ArgumentCaptor.forClass(Runnable.class);
        verify(emitter).onTimeout(timeout.capture());

        timeout.getValue().run();

        assertThat(payloads(emitter)).contains(new ErrorEvent("/problems/assistant-unreachable", "Service injoignable",
                "Le service ne répond pas.", null, true, null));
        verify(emitter).complete();
        assertThat(listener.cancelled()).isTrue();
    }

    @Test
    void an_error_event_carries_the_usage_of_the_calls_finished_before_it() throws Exception {
        SseEmitter emitter = mock(SseEmitter.class);
        SseAssistantListener listener = new SseAssistantListener(emitter);
        ErrorEvent error = AssistantErrors.internal();

        listener.error(error);
        listener.failed(new Usage(100, 10, 5, 20));
        listener.error(error);

        assertThat(payloads(emitter)).contains(error, new ErrorEvent(error.type(), error.title(), error.detail(),
                null, false, new UsageDto(100, 10, 5, 20)));
    }

    @Test
    void an_error_without_any_finished_call_has_no_usage() throws Exception {
        SseEmitter emitter = mock(SseEmitter.class);
        SseAssistantListener listener = new SseAssistantListener(emitter);

        listener.failed(Usage.ZERO);
        listener.error(AssistantErrors.internal());

        assertThat(payloads(emitter)).contains(AssistantErrors.internal());
    }
}
