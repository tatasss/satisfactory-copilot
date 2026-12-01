package com.satisfactorycopilot.claude;

import com.satisfactorycopilot.application.assistant.ModelException;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Les lignes d'une réponse HTTP, avec un délai d'inactivité : si aucune ligne n'arrive pendant {@code idleTimeout},
 * la lecture échoue en {@link ModelException.Kind#UNREACHABLE} et le flux est fermé.
 *
 * <p>Le {@code HttpClient} du JDK n'a pas de délai de lecture du corps : un fil virtuel lit les lignes et les dépose
 * dans une file, que l'appelant lit avec un délai. Les lignes sont ainsi remises sur le fil de l'appelant, que
 * l'écouteur n'a pas à protéger. Une interruption de ce fil ferme le flux et se propage.
 */
final class LineSource implements AutoCloseable {

    /** Fin du flux. */
    private static final Object END = new Object();

    private final BlockingQueue<Object> queue = new LinkedBlockingQueue<>();
    private final InputStream stream;
    private final Duration idleTimeout;
    private final Thread reader;

    LineSource(InputStream stream, Duration idleTimeout) {
        this.stream = stream;
        this.idleTimeout = idleTimeout;
        this.reader = Thread.ofVirtual().name("claude-sse").start(this::pump);
    }

    private void pump() {
        try (BufferedReader lines = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = lines.readLine()) != null) {
                queue.add(line);
            }
            queue.add(END);
        } catch (IOException | RuntimeException e) {
            queue.add(e);
        }
    }

    /**
     * La ligne suivante, sans son saut de ligne ; {@code null} à la fin du flux.
     *
     * @throws ModelException {@code UNREACHABLE} si le flux casse, se tait trop longtemps ou si le fil est interrompu
     */
    String next() {
        Object item;
        try {
            item = queue.poll(idleTimeout.toNanos(), TimeUnit.NANOSECONDS);
        } catch (InterruptedException e) {
            close();
            Thread.currentThread().interrupt();
            throw new ModelException(ModelException.Kind.UNREACHABLE, "Appel au modèle interrompu.", null, e);
        }
        switch (item) {
            case null -> {
                close();
                throw new ModelException(ModelException.Kind.UNREACHABLE,
                        "Le flux du modèle s'est tu pendant " + idleTimeout.toMillis() + " ms.");
            }
            case String line -> {
                return line;
            }
            case Exception e -> {
                throw new ModelException(ModelException.Kind.UNREACHABLE,
                        "Le flux du modèle a été coupé (" + e.getClass().getSimpleName() + ").", null, e);
            }
            default -> {
                // Fin du flux : les appels suivants la retrouvent.
                queue.add(END);
                return null;
            }
        }
    }

    @Override
    public void close() {
        try {
            stream.close();
        } catch (IOException e) {
            // Le flux est déjà cassé : rien de plus à faire.
        }
        reader.interrupt();
    }
}
