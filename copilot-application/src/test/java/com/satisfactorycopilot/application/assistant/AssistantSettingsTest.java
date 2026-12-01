package com.satisfactorycopilot.application.assistant;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AssistantSettingsTest {

    private static final List<String> MODELS = List.of("claude-haiku-5-5", "claude-sonnet-5-5");

    @Test
    void the_short_form_takes_the_limits_of_the_decisions() {
        AssistantSettings settings = new AssistantSettings("claude-sonnet-5-5", "medium", MODELS,
                AssistantSettings.EFFORTS);

        assertThat(settings.maxToolRounds()).isEqualTo(6);
        assertThat(settings.maxOutputTokens()).isEqualTo(8000);
        assertThat(settings.maxExchanges()).isEqualTo(20);
        assertThat(settings.maxQuestionLength()).isEqualTo(2000);
        assertThat(AssistantSettings.EFFORTS).containsExactly("low", "medium", "high", "xhigh", "max");
    }

    @Test
    void a_default_model_outside_the_allowed_list_is_refused_in_french() {
        assertThatThrownBy(() -> new AssistantSettings("gpt-5", "medium", MODELS, AssistantSettings.EFFORTS))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("gpt-5").hasMessageContaining("modèle par défaut");
    }

    @Test
    void a_default_effort_outside_the_allowed_list_is_refused_in_french() {
        assertThatThrownBy(() -> new AssistantSettings("claude-sonnet-5-5", "ultra", MODELS,
                AssistantSettings.EFFORTS))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("ultra").hasMessageContaining("effort par défaut");
    }

    @Test
    void a_limit_below_one_is_refused() {
        assertThatThrownBy(() -> new AssistantSettings("claude-sonnet-5-5", "medium", MODELS,
                AssistantSettings.EFFORTS, 0, 8000, 20, 2000)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AssistantSettings("claude-sonnet-5-5", "medium", MODELS,
                AssistantSettings.EFFORTS, 6, 8000, 0, 2000)).isInstanceOf(IllegalArgumentException.class);
    }
}
