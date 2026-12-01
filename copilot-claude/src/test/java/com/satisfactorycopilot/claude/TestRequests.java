package com.satisfactorycopilot.claude;

import com.satisfactorycopilot.application.assistant.ModelMessage;
import com.satisfactorycopilot.application.assistant.ModelRequest;
import com.satisfactorycopilot.application.tools.ToolDefinition;

import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/** Requêtes et clients de test. La clé est factice : aucun test n'appelle la vraie API. */
final class TestRequests {

    /**
     * Ressemble à une vraie clé, pour vérifier qu'aucun message ni journal ne la reprend. Écrite en deux morceaux pour
     * que le texte du fichier ne ressemble pas à une clé : le hook pre-commit et gitleaks la refuseraient (D-131).
     */
    static final String KEY = "sk-ant-" + "api03-CLE-DE-TEST-0123456789-abcdefXYZ";

    private TestRequests() {
    }

    static ClaudeLanguageModel model(FakeAnthropic server) {
        return model(server, Duration.ofSeconds(10));
    }

    static ClaudeLanguageModel model(FakeAnthropic server, Duration idleTimeout) {
        return new ClaudeLanguageModel(KEY, server.url(), Duration.ofSeconds(2), idleTimeout);
    }

    static List<ToolDefinition> tools() {
        return List.of(
                new ToolDefinition("search_items", "Search items", "Find items.",
                        """
                        {"type":"object","properties":{"query":{"type":"string"},"limit":{"type":"integer"}},\
                        "required":["query"]}""",
                        "{}", arguments -> null),
                new ToolDefinition("plan_production", "Plan", "Plan a production.",
                        """
                        {"type":"object","properties":{"mode":{"type":"string","enum":["FIXED","MAXIMISE"]}}}""",
                        "{}", arguments -> null));
    }

    static ModelRequest request(ModelMessage... messages) {
        return request(true, messages);
    }

    static ModelRequest request(boolean toolsEnabled, ModelMessage... messages) {
        List<ModelMessage> list = new ArrayList<>(List.of(messages));
        if (list.isEmpty()) {
            list.add(ModelMessage.user("Combien de fer ?"));
        }
        return new ModelRequest("claude-sonnet-5-5", "medium", 8000, "Tu es l'assistant de l'usine.", tools(),
                toolsEnabled, list);
    }

    static URI unusedUrl() {
        return URI.create("http://127.0.0.1:1");
    }
}
