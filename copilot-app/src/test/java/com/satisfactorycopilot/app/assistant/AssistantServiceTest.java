package com.satisfactorycopilot.app.assistant;

import com.satisfactorycopilot.app.FixtureDocs;
import com.satisfactorycopilot.app.api.dto.AssistantRequestDto;
import com.satisfactorycopilot.application.assistant.AssistantListener;
import com.satisfactorycopilot.application.assistant.AssistantQuestion;
import com.satisfactorycopilot.application.assistant.AssistantUseCase;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

/** Ce que le service garde du rapport d'un client avant de le donner au cas d'usage (D-133). */
class AssistantServiceTest {

    private final AssistantProperties properties = new AssistantProperties("cle-de-test", "", "",
            List.of(new AssistantProperties.AllowedModel("claude-sonnet-5-5", "Sonnet 5.5")), 6, 8000, 20, 2000, 20000, 200000, 2);
    private final AssistantUseCase useCase = mock(AssistantUseCase.class);
    private final AssistantService service = new AssistantService(properties, properties.settings(), useCase,
            FixtureDocs.catalogSource());

    private static AssistantRequestDto request(List<String> schematicIds, List<String> alternateIds) {
        return JsonMapper.shared().readValue("{\"report\": " + AssistantFixtures.reportJson(schematicIds, alternateIds)
                + ", \"question\": \"Pourquoi ?\"}", AssistantRequestDto.class);
    }

    private AssistantQuestion asked(AssistantRequestDto request) {
        service.ask(request);
        ArgumentCaptor<AssistantQuestion> captor = ArgumentCaptor.forClass(AssistantQuestion.class);
        verify(useCase, timeout(5000)).answer(captor.capture(), any(AssistantListener.class));
        return captor.getValue();
    }

    @Test
    void the_progress_of_the_client_reaches_the_use_case_untouched() {
        AssistantQuestion question = asked(request(List.of("Schematic_Nope_C", "", "Schematic_Nope_C"),
                List.of("Recipe_Alternate_Plastic_1_C", "Recipe_Nope_C")));

        assertThat(question.report().progress().schematicIds()).containsExactly("Schematic_Nope_C", "",
                "Schematic_Nope_C");
        assertThat(question.report().progress().alternateRecipeIds()).containsExactly("Recipe_Alternate_Plastic_1_C",
                "Recipe_Nope_C");
    }

    @Test
    void recipe_names_come_from_the_catalog_and_fall_back_to_the_id() {
        AssistantQuestion question = asked(request(List.of(), List.of()));

        assertThat(question.recipeName().apply("Recipe_Alternate_Plastic_1_C")).isNotBlank()
                .isNotEqualTo("Recipe_Alternate_Plastic_1_C");
        assertThat(question.recipeName().apply("Recipe_Nope_C")).isEqualTo("Recipe_Nope_C");
        assertThat(question.recipeName().apply("")).isEmpty();
    }

    @Test
    void item_names_come_from_the_catalog_and_fall_back_to_the_id() {
        AssistantQuestion question = asked(request(List.of(), List.of()));

        assertThat(question.itemName().apply("Desc_Plastic_C")).isEqualTo("Plastique");
        assertThat(question.itemName().apply("Desc_Nope_C")).isEqualTo("Desc_Nope_C");
        assertThat(question.itemName().apply("")).isEmpty();
    }

    @Test
    void without_a_key_nothing_is_started() {
        AssistantProperties noKey = new AssistantProperties("  ", "", "", properties.allowedModels(), 6, 8000, 20, 2000, 20000, 200000, 2);
        AssistantService unavailable = new AssistantService(noKey, noKey.settings(), useCase,
                FixtureDocs.catalogSource());

        assertThatThrownBy(() -> unavailable.ask(request(List.of(), List.of())))
                .isInstanceOf(AssistantUnavailableException.class);
    }

    @Test
    void a_third_simultaneous_question_is_refused_as_busy_and_the_slot_is_freed_at_the_end() throws Exception {
        java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.atomic.AtomicInteger started = new java.util.concurrent.atomic.AtomicInteger();
        org.mockito.Mockito.doAnswer(call -> {
            started.incrementAndGet();
            release.await();
            return null;
        }).when(useCase).answer(any(AssistantQuestion.class), any(AssistantListener.class));

        service.ask(request(List.of(), List.of()));
        service.ask(request(List.of(), List.of()));

        assertThatThrownBy(() -> service.ask(request(List.of(), List.of())))
                .isInstanceOf(AssistantBusyException.class);

        release.countDown();
        RuntimeException last = null;
        for (int i = 0; i < 100; i++) {
            try {
                service.ask(request(List.of(), List.of()));
                return;
            } catch (AssistantBusyException e) {
                last = e;
                Thread.sleep(50);
            }
        }
        throw last;
    }
}
