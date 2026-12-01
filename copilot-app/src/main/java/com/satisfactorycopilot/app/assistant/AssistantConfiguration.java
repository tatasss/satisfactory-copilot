package com.satisfactorycopilot.app.assistant;

import com.satisfactorycopilot.application.assistant.AssistantSettings;
import com.satisfactorycopilot.application.assistant.AssistantUseCase;
import com.satisfactorycopilot.application.assistant.LanguageModel;
import com.satisfactorycopilot.application.catalog.CatalogQueries;
import com.satisfactorycopilot.application.catalog.CatalogSource;
import com.satisfactorycopilot.application.planning.PlanningUseCase;
import com.satisfactorycopilot.application.tools.CopilotTools;
import com.satisfactorycopilot.claude.ClaudeLanguageModel;
import com.satisfactorycopilot.solver.ProductionPlanner;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Les cas d'usage et l'adaptateur de l'assistant n'ont aucune annotation Spring : ils sont déclarés ici comme beans
 * (D-26). Sans clé API, le modèle de langage déclaré n'est jamais appelé : le service refuse la question avant.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AssistantProperties.class)
public class AssistantConfiguration {

    @Bean
    AssistantSettings assistantSettings(AssistantProperties properties) {
        return properties.settings();
    }

    @Bean
    LanguageModel languageModel(AssistantProperties properties) {
        if (!properties.available()) {
            return (request, listener) -> {
                throw new IllegalStateException("Assistant indisponible : aucune clé API.");
            };
        }
        try {
            return new ClaudeLanguageModel(properties.apiKey());
        } catch (IllegalArgumentException e) {
            // Le message de l'adaptateur ne cite pas la clé ; on ne la cite pas non plus.
            throw new InvalidAssistantSettingsException(
                    "La clé API (ANTHROPIC_API_KEY) est vide ou contient des caractères interdits.", e);
        }
    }

    /** Les outils sont construits comme ceux du serveur MCP : catalogue, requêtes et plans du même catalogue. */
    @Bean
    AssistantUseCase assistantUseCase(LanguageModel model, CatalogSource catalogSource, ProductionPlanner planner,
                                      AssistantSettings settings) {
        CopilotTools tools = new CopilotTools(catalogSource, new CatalogQueries(catalogSource),
                new PlanningUseCase(catalogSource, planner));
        return new AssistantUseCase(model, tools, settings);
    }

    @Bean
    AssistantService assistantService(AssistantProperties properties, AssistantSettings settings,
                                      AssistantUseCase useCase, CatalogSource catalogSource) {
        return new AssistantService(properties, settings, useCase, catalogSource);
    }
}
