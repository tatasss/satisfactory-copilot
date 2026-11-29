package com.satisfactorycopilot.mcp;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class McpMainTest {

    @Test
    void an_unexpected_startup_failure_is_explained_in_french_before_its_trace_and_stdout_stays_empty()
            throws InterruptedException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();

        int code = McpMain.run(Map.of(), new ByteArrayInputStream(new byte[0]),
                new PrintStream(out, true, StandardCharsets.UTF_8), new PrintStream(err, true, StandardCharsets.UTF_8),
                env -> {
                    throw new UncheckedIOException(new IOException("disque illisible"));
                });

        String stderr = err.toString(StandardCharsets.UTF_8);
        assertThat(code).isEqualTo(1);
        assertThat(out.size()).isZero();
        assertThat(stderr).startsWith("Satisfactory Copilot (MCP) ne peut pas démarrer : erreur inattendue en chargeant"
                + " les données du jeu (java.io.IOException: disque illisible).");
        assertThat(stderr).contains("Correction : vérifier que le dossier de SATISFACTORY_DOCS_DIR est lisible");
        assertThat(stderr).contains("java.io.UncheckedIOException");
        assertThat(stderr.indexOf("Correction")).isLessThan(stderr.indexOf("java.io.UncheckedIOException"));
    }
}
