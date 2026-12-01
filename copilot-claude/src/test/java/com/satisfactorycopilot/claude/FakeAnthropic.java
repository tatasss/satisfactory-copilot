package com.satisfactorycopilot.claude;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import tools.jackson.databind.JsonNode;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Un faux serveur de l'API Claude (le {@code HttpServer} du JDK, sur un port libre de la boucle locale) : il rejoue,
 * dans l'ordre, les réponses qu'on lui a écrites et garde les requêtes reçues. Aucun appel réseau réel.
 */
final class FakeAnthropic implements AutoCloseable {

    /** Une requête reçue : méthode, chemin, en-têtes et corps. */
    record Received(String method, String path, Map<String, List<String>> headers, String body) {

        String header(String name) {
            return headers.entrySet().stream().filter(e -> e.getKey().equalsIgnoreCase(name))
                    .flatMap(e -> e.getValue().stream()).findFirst().orElse(null);
        }

        JsonNode json() {
            return Json.MAPPER.readTree(body);
        }
    }

    @FunctionalInterface
    private interface Reply {
        void send(HttpExchange exchange) throws Exception;
    }

    private final HttpServer server;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private final ConcurrentLinkedDeque<Reply> script = new ConcurrentLinkedDeque<>();
    private final CountDownLatch release = new CountDownLatch(1);
    final List<Received> received = new CopyOnWriteArrayList<>();

    FakeAnthropic() {
        try {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        server.setExecutor(executor);
        server.createContext("/", this::handle);
        server.start();
    }

    URI url() {
        return URI.create("http://127.0.0.1:" + server.getAddress().getPort());
    }

    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            received.add(new Received(exchange.getRequestMethod(), exchange.getRequestURI().getPath(),
                    Map.copyOf(exchange.getRequestHeaders()), body));
            Reply reply = script.pollFirst();
            if (reply == null) {
                exchange.sendResponseHeaders(500, -1);
                return;
            }
            reply.send(exchange);
        } catch (Exception e) {
            // Le client est parti en cours de route (test d'interruption, de silence) : rien à signaler.
        }
    }

    /** Une réponse en flux SSE, lue dans {@code src/test/resources/sse/}. */
    FakeAnthropic stream(String resource) {
        return streamText(resource(resource));
    }

    FakeAnthropic streamText(String sse) {
        script.add(exchange -> {
            exchange.getResponseHeaders().add("content-type", "text/event-stream");
            exchange.getResponseHeaders().add("request-id", "req_ok");
            exchange.sendResponseHeaders(200, 0);
            OutputStream out = exchange.getResponseBody();
            out.write(sse.getBytes(StandardCharsets.UTF_8));
            out.flush();
        });
        return this;
    }

    /** Un refus HTTP, avec un corps JSON et des en-têtes (par paires nom, valeur). */
    FakeAnthropic error(int status, String body, String... headers) {
        script.add(exchange -> {
            exchange.getResponseHeaders().add("content-type", "application/json");
            exchange.getResponseHeaders().add("request-id", "req_err");
            for (int i = 0; i < headers.length; i += 2) {
                exchange.getResponseHeaders().add(headers[i], headers[i + 1]);
            }
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
            if (bytes.length > 0) {
                exchange.getResponseBody().write(bytes);
            }
        });
        return this;
    }

    /** Envoie {@code start} puis se tait, jusqu'à la fermeture du faux serveur. */
    FakeAnthropic streamThenSilence(String start) {
        script.add(exchange -> {
            exchange.getResponseHeaders().add("content-type", "text/event-stream");
            exchange.sendResponseHeaders(200, 0);
            exchange.getResponseBody().write(start.getBytes(StandardCharsets.UTF_8));
            exchange.getResponseBody().flush();
            release.await(30, TimeUnit.SECONDS);
        });
        return this;
    }

    /** Se tait avant même les en-têtes de la réponse. */
    FakeAnthropic silenceBeforeHeaders() {
        script.add(exchange -> release.await(30, TimeUnit.SECONDS));
        return this;
    }

    /** Envoie un flux événement par événement, avec une pause entre deux : il dure plus que le délai d'inactivité. */
    FakeAnthropic streamSlowly(String resource, long pauseMillis) {
        script.add(exchange -> {
            exchange.getResponseHeaders().add("content-type", "text/event-stream");
            exchange.sendResponseHeaders(200, 0);
            OutputStream out = exchange.getResponseBody();
            for (String event : resource(resource).split("\n\n")) {
                out.write((event + "\n\n").getBytes(StandardCharsets.UTF_8));
                out.flush();
                Thread.sleep(pauseMillis);
            }
        });
        return this;
    }

    static String resource(String name) {
        try (InputStream in = FakeAnthropic.class.getResourceAsStream("/sse/" + name)) {
            if (in == null) {
                throw new IllegalArgumentException("Fixture introuvable : " + name);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public void close() {
        release.countDown();
        server.stop(0);
        executor.shutdownNow();
    }
}
