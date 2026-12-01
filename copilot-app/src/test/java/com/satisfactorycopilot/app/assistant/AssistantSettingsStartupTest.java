package com.satisfactorycopilot.app.assistant;

import com.satisfactorycopilot.app.FixtureDocs;
import com.satisfactorycopilot.application.assistant.AssistantSettings;
import com.satisfactorycopilot.application.catalog.CatalogSource;
import com.satisfactorycopilot.solver.ProductionPlanner;
import org.junit.jupiter.api.Test;
import org.springframework.boot.diagnostics.FailureAnalysis;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Réglages de l'assistant au démarrage : défauts, valeurs vides, refus en français, clé jamais affichée (D-131, D-132). */
class AssistantSettingsStartupTest {

    @Configuration(proxyBeanMethods = false)
    @Import(AssistantConfiguration.class)
    static class Fixture {
        @Bean
        CatalogSource catalogSource() {
            return FixtureDocs.catalogSource();
        }

        @Bean
        ProductionPlanner planner() {
            return new ProductionPlanner();
        }
    }

    private final ApplicationContextRunner runner = new ApplicationContextRunner().withUserConfiguration(Fixture.class)
            .withPropertyValues("copilot.assistant.allowed-models[0].id=claude-haiku-5-5",
                    "copilot.assistant.allowed-models[1].id=claude-sonnet-5-5");

    @Test
    void empty_or_blank_model_and_effort_mean_the_defaults() {
        runner.withPropertyValues("copilot.assistant.model=", "copilot.assistant.effort=   ").run(context -> {
            AssistantSettings settings = context.getBean(AssistantSettings.class);
            assertThat(settings.defaultModel()).isEqualTo("claude-sonnet-5-5");
            assertThat(settings.defaultEffort()).isEqualTo("medium");
        });
    }

    @Test
    void a_default_model_outside_the_allowed_list_fails_the_startup_with_a_french_message() {
        runner.withPropertyValues("copilot.assistant.model=gpt-9").run(context -> {
            assertThat(context).hasFailed();
            Throwable cause = context.getStartupFailure();
            while (cause != null && !(cause instanceof InvalidAssistantSettingsException)) {
                cause = cause.getCause();
            }
            assertThat(cause).isNotNull();
            FailureAnalysis analysis = new AssistantFailureAnalyzer().analyze(context.getStartupFailure());
            assertThat(analysis.getDescription()).contains("Le modèle par défaut « gpt-9 »", "claude-haiku-5-5");
            assertThat(analysis.getAction()).contains("ANTHROPIC_MODEL");
        });
    }

    @Test
    void a_default_effort_outside_the_efforts_fails_the_startup() {
        runner.withPropertyValues("copilot.assistant.effort=turbo").run(context -> {
            assertThat(context).hasFailed();
            FailureAnalysis analysis = new AssistantFailureAnalyzer().analyze(context.getStartupFailure());
            assertThat(analysis.getDescription()).contains("L'effort par défaut « turbo »");
        });
    }

    @Test
    void the_key_never_appears_in_the_properties_to_string() {
        AssistantProperties properties = new AssistantProperties("sk-ant-secret-value", "", "",
                List.of(new AssistantProperties.AllowedModel("claude-sonnet-5-5", "Sonnet 5.5")), 6, 8000, 20, 2000, 20000, 200000, 2);

        assertThat(properties.toString()).doesNotContain("sk-ant-secret-value").contains("définie");
        assertThat(properties.available()).isTrue();
    }

    @Test
    void a_blank_key_is_unavailable_and_a_key_with_forbidden_characters_fails_without_quoting_it() {
        runner.withPropertyValues("copilot.assistant.api-key=   ").run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBean(AssistantProperties.class).available()).isFalse();
        });
        runner.withPropertyValues("copilot.assistant.api-key=clé-secrète-é").run(context -> {
            assertThat(context).hasFailed();
            assertThat(String.valueOf(new AssistantFailureAnalyzer().analyze(context.getStartupFailure())
                    .getDescription())).doesNotContain("clé-secrète");
        });
    }
}
