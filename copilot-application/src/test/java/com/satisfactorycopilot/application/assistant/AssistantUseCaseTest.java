package com.satisfactorycopilot.application.assistant;

import com.satisfactorycopilot.application.FixtureCatalog;
import com.satisfactorycopilot.application.assistant.AssistantListener.Done;
import com.satisfactorycopilot.application.assistant.AssistantQuestion.Exchange;
import com.satisfactorycopilot.application.assistant.ModelBlock.Opaque;
import com.satisfactorycopilot.application.assistant.ModelBlock.Text;
import com.satisfactorycopilot.application.assistant.ModelBlock.ToolResult;
import com.satisfactorycopilot.application.assistant.ModelBlock.ToolUse;
import com.satisfactorycopilot.application.assistant.ModelMessage.Role;
import com.satisfactorycopilot.application.assistant.ModelReply.Stop;
import com.satisfactorycopilot.application.assistant.ModelReply.Usage;
import com.satisfactorycopilot.application.catalog.CatalogQueries;
import com.satisfactorycopilot.application.catalog.CatalogSource;
import com.satisfactorycopilot.application.planning.FieldError;
import com.satisfactorycopilot.application.planning.PlanningUseCase;
import com.satisfactorycopilot.application.tools.CopilotTools;
import com.satisfactorycopilot.application.tools.ToolDefinition;
import com.satisfactorycopilot.solver.ProductionPlanner;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

class AssistantUseCaseTest {

    private static final AssistantSettings SETTINGS = new AssistantSettings("claude-sonnet-5-5", "medium",
            List.of("claude-haiku-5-5", "claude-sonnet-5-5", "claude-opus-5-5"),
            List.of("low", "medium", "high", "xhigh", "max"), 6, 8000, 20, 2000);

    private static final Usage CALL = new Usage(100, 10, 5, 20);

    private final CatalogSource source = FixtureCatalog.catalogSource();
    private final CopilotTools tools = new CopilotTools(source, new CatalogQueries(source, Map.of()),
            new PlanningUseCase(source, new ProductionPlanner()));
    private final ScriptedModel model = new ScriptedModel();
    private final AssistantUseCase useCase = new AssistantUseCase(model, tools, SETTINGS);
    private final RecordingListener listener = new RecordingListener();

    private static AssistantQuestion ask(String question) {
        return new AssistantQuestion(SampleReport.report(), SampleReport.ITEM_NAME,
                SampleReport.RECIPE_NAME, List.of(), question, null, null);
    }

    private static AssistantQuestion ask(String question, List<Exchange> history, String modelId, String effort) {
        return new AssistantQuestion(SampleReport.report(), SampleReport.ITEM_NAME,
                SampleReport.RECIPE_NAME, history, question, modelId, effort);
    }

    private static ModelReply end(String text) {
        return new ModelReply(List.of(new Text(text)), Stop.END, CALL);
    }

    private static ModelReply wantsTools(ModelBlock... blocks) {
        return new ModelReply(List.of(blocks), Stop.TOOL_USE, CALL);
    }

    private static ToolUse search(String id) {
        return new ToolUse(id, "search_items", "{\"query\":\"plastique\"}");
    }

    private static List<Exchange> exchanges(int count) {
        List<Exchange> history = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            history.add(new Exchange("question " + i, "réponse " + i));
        }
        return history;
    }

    private InvalidAssistantRequestException refused(AssistantQuestion question) {
        InvalidAssistantRequestException e = catchThrowableOfType(InvalidAssistantRequestException.class,
                () -> useCase.answer(question, listener));
        assertThat(e).as("refus attendu").isNotNull();
        assertThat(model.requests).as("aucun appel au modèle").isEmpty();
        assertThat(listener.done).isEmpty();
        return e;
    }

    // --- Contrôles avant tout appel

    @Test
    void a_model_outside_the_list_is_refused_before_any_call() {
        InvalidAssistantRequestException e = refused(ask("Pourquoi ?", List.of(), "gpt-5", null));

        assertThat(e.kind()).isEqualTo(InvalidAssistantRequestException.Kind.INVALID_REQUEST);
        assertThat(e.errors()).extracting(FieldError::field).containsExactly("model");
        assertThat(e.errors().getFirst().message()).contains("gpt-5").contains("claude-sonnet-5-5");
    }

    @Test
    void an_effort_outside_the_list_is_refused_before_any_call() {
        InvalidAssistantRequestException e = refused(ask("Pourquoi ?", List.of(), null, "ultra"));

        assertThat(e.errors()).extracting(FieldError::field).containsExactly("effort");
    }

    @Test
    void a_missing_or_blank_question_is_refused() {
        assertThat(refused(ask(null)).errors()).extracting(FieldError::field).containsExactly("question");
        assertThat(refused(ask("   ")).errors()).extracting(FieldError::field).containsExactly("question");
    }

    @Test
    void a_question_over_the_limit_is_refused_and_one_at_the_limit_is_not() {
        InvalidAssistantRequestException e = refused(ask("a".repeat(2001)));

        assertThat(e.errors()).extracting(FieldError::field).containsExactly("question");
        assertThat(e.errors().getFirst().message()).contains("2000");

        model.then(end("ok"));
        useCase.answer(ask("a".repeat(2000)), listener);
        assertThat(model.requests).hasSize(1);
    }

    @Test
    void every_field_error_is_reported_together() {
        InvalidAssistantRequestException e = refused(ask(" ", List.of(), "gpt-5", "ultra"));

        assertThat(e.errors()).extracting(FieldError::field).containsExactly("model", "effort", "question");
    }

    @Test
    void a_history_that_leaves_no_room_for_the_question_is_a_conversation_too_long() {
        InvalidAssistantRequestException e = refused(ask("Et ensuite ?", exchanges(20), null, null));

        assertThat(e.kind()).isEqualTo(InvalidAssistantRequestException.Kind.CONVERSATION_TOO_LONG);
        assertThat(e.errors()).extracting(FieldError::field).containsExactly("history");
    }

    @Test
    void nineteen_past_exchanges_and_the_question_make_the_twenty_allowed() {
        model.then(end("ok"));

        useCase.answer(ask("Et ensuite ?", exchanges(19), null, null), listener);

        assertThat(model.requests).hasSize(1);
        assertThat(model.requests.getFirst().messages()).hasSize(39);
    }

    @Test
    void a_history_entry_without_question_or_answer_is_refused() {
        InvalidAssistantRequestException e = refused(ask("Et ensuite ?",
                List.of(new Exchange("question", null), new Exchange(null, "réponse")), null, null));

        assertThat(e.errors()).extracting(FieldError::field).containsExactly("history[0].answer",
                "history[1].question");
    }

    @Test
    void an_exchange_with_a_blank_answer_or_question_is_left_out_of_the_request_but_still_counts() {
        model.then(end("ok"));
        List<Exchange> history = List.of(new Exchange("Q1", "R1"), new Exchange("Q2", ""),
                new Exchange("  ", "R3"), new Exchange("Q4", "R4"));

        useCase.answer(ask("Q5", history, null, null), listener);

        assertThat(model.requests.getFirst().messages()).containsExactly(ModelMessage.user("Q1"),
                ModelMessage.assistant("R1"), ModelMessage.user("Q4"), ModelMessage.assistant("R4"),
                ModelMessage.user("Q5"));
    }

    @Test
    void a_blank_exchange_counts_in_the_exchange_limit() {
        List<Exchange> history = new ArrayList<>(exchanges(19));
        history.set(3, new Exchange("Q", ""));
        history.add(new Exchange("Q", ""));

        InvalidAssistantRequestException e = refused(ask("Et ensuite ?", history, null, null));

        assertThat(e.kind()).isEqualTo(InvalidAssistantRequestException.Kind.CONVERSATION_TOO_LONG);
    }

    @Test
    void a_history_text_over_the_limit_is_truncated_not_refused() {
        model.then(end("ok"));
        String longText = "a".repeat(20_001);

        useCase.answer(ask("Q", List.of(new Exchange(longText, "R"), new Exchange("Q", longText)), null, null), listener);

        List<ModelMessage> sent = model.requests.getFirst().messages();
        String question = ((Text) sent.get(0).blocks().getFirst()).text();
        String answer = ((Text) sent.get(3).blocks().getFirst()).text();
        assertThat(question).hasSize(20_000).startsWith("aaaa").endsWith("[…]");
        assertThat(answer).hasSize(20_000).endsWith(" […]");
        assertThat(((Text) sent.get(1).blocks().getFirst()).text()).isEqualTo("R");
    }

    @Test
    void a_history_text_at_the_limit_is_sent_whole_and_a_cut_never_splits_a_surrogate_pair() {
        model.then(end("ok"));
        String atLimit = "a".repeat(20_000);
        // Le point de coupe (20 000 - 4 = 19 996) tombe au milieu de la paire de substitution d'un emoji.
        String emoji = "a".repeat(19_995) + "\uD83C\uDFED" + "b".repeat(100);

        useCase.answer(ask("Q", List.of(new Exchange(atLimit, "R"), new Exchange(emoji, "R")), null, null), listener);

        List<ModelMessage> sent = model.requests.getFirst().messages();
        assertThat(((Text) sent.get(0).blocks().getFirst()).text()).isEqualTo(atLimit);
        String cut = ((Text) sent.get(2).blocks().getFirst()).text();
        assertThat(cut).hasSize(19_999).endsWith("a […]").doesNotContain("\uD83C");
    }

    @Test
    void a_digest_over_the_limit_is_refused_on_the_report() {
        AssistantSettings small = new AssistantSettings("claude-sonnet-5-5", "medium",
                List.of("claude-sonnet-5-5"), AssistantSettings.EFFORTS, 6, 8000, 20, 2000, 20_000, 100);
        AssistantUseCase strict = new AssistantUseCase(model, tools, small);

        InvalidAssistantRequestException e = catchThrowableOfType(InvalidAssistantRequestException.class,
                () -> strict.answer(ask("Pourquoi ?"), listener));

        assertThat(e).isNotNull();
        assertThat(e.kind()).isEqualTo(InvalidAssistantRequestException.Kind.INVALID_REQUEST);
        assertThat(e.errors()).extracting(FieldError::field).containsExactly("report");
        assertThat(e.errors().getFirst().message()).isEqualTo("Le rapport est trop volumineux pour l'assistant.");
        assertThat(model.requests).isEmpty();
    }

    // --- La requête

    @Test
    void a_plain_answer_streams_its_text_and_ends_with_the_defaults() {
        model.then(List.of("Bon", "jour"), end("Bonjour"));

        useCase.answer(ask("Pourquoi ?"), listener);

        assertThat(listener.text).hasToString("Bonjour");
        assertThat(listener.tools).isEmpty();
        assertThat(listener.done).containsExactly(new Done("claude-sonnet-5-5", CALL, 0, Stop.END));
        ModelRequest request = model.requests.getFirst();
        assertThat(request.model()).isEqualTo("claude-sonnet-5-5");
        assertThat(request.effort()).isEqualTo("medium");
        assertThat(request.maxOutputTokens()).isEqualTo(8000);
        assertThat(request.toolsEnabled()).isTrue();
        assertThat(request.messages()).containsExactly(ModelMessage.user("Pourquoi ?"));
    }

    @Test
    void the_chosen_model_and_effort_replace_the_defaults() {
        model.then(end("ok"));

        useCase.answer(ask("Pourquoi ?", List.of(), "claude-opus-5-5", "max"), listener);

        assertThat(model.requests.getFirst().model()).isEqualTo("claude-opus-5-5");
        assertThat(model.requests.getFirst().effort()).isEqualTo("max");
        assertThat(listener.done.getFirst().model()).isEqualTo("claude-opus-5-5");
    }

    @Test
    void the_system_prompt_is_the_fixed_text_then_the_digest() {
        model.then(end("ok"));

        useCase.answer(ask("Pourquoi ?"), listener);

        String expectedDigest = FactoryDigest.of(SampleReport.report(), SampleReport.ITEM_NAME,
                SampleReport.RECIPE_NAME);
        assertThat(model.requests.getFirst().system())
                .isEqualTo(AssistantUseCase.SYSTEM_PROMPT + (char) 10 + (char) 10 + expectedDigest);
        assertThat(AssistantUseCase.SYSTEM_PROMPT).contains("français").contains("plan_production")
                .contains("factory_machines").contains("n'inventes aucun chiffre");
    }

    @Test
    void the_five_tools_are_declared_in_a_fixed_order() {
        model.then(end("ok"));

        useCase.answer(ask("Pourquoi ?"), listener);

        assertThat(model.requests.getFirst().tools()).extracting(ToolDefinition::name)
                .containsExactly("search_items", "list_alternate_recipes", "list_mam_research", "plan_production",
                        "factory_machines");
    }

    @Test
    void the_history_is_sent_as_plain_text_before_the_question() {
        model.then(end("ok"));
        List<Exchange> history = List.of(new Exchange("Q1", "R1"), new Exchange("Q2", "R2"));

        useCase.answer(ask("Q3", history, null, null), listener);

        assertThat(model.requests.getFirst().messages()).containsExactly(ModelMessage.user("Q1"),
                ModelMessage.assistant("R1"), ModelMessage.user("Q2"), ModelMessage.assistant("R2"),
                ModelMessage.user("Q3"));
    }

    // --- La boucle d'outils

    @Test
    void a_tool_call_is_announced_run_and_answered_to_the_model_with_the_whole_reply_replayed() {
        Opaque thinking = new Opaque("{\"type\":\"thinking\",\"thinking\":\"…\",\"signature\":\"abc\"}");
        ModelReply first = wantsTools(thinking, new Text("Je regarde."), search("t1"));
        model.then(List.of("Je regarde."), first).then(List.of("Voilà."), end("Voilà."));

        useCase.answer(ask("Pourquoi ?"), listener);

        assertThat(listener.tools).containsExactly("search_items=Recherche d'items…");
        assertThat(listener.text).hasToString("Je regarde.\n\nVoilà.");
        assertThat(model.requests).hasSize(2);
        List<ModelMessage> second = model.requests.get(1).messages();
        assertThat(second).hasSize(3);
        assertThat(second.get(0)).isEqualTo(ModelMessage.user("Pourquoi ?"));
        assertThat(second.get(1)).isEqualTo(new ModelMessage(Role.ASSISTANT, first.blocks()));
        assertThat(second.get(1).blocks()).containsExactly(thinking, new Text("Je regarde."), search("t1"));
        assertThat(second.get(2).role()).isEqualTo(Role.USER);
        assertThat(second.get(2).blocks()).singleElement().isInstanceOfSatisfying(ToolResult.class, result -> {
            assertThat(result.toolUseId()).isEqualTo("t1");
            assertThat(result.error()).isFalse();
            assertThat(result.text()).startsWith("{\"items\":");
        });
        assertThat(model.requests.get(1).toolsEnabled()).isTrue();
        assertThat(listener.done).containsExactly(new Done("claude-sonnet-5-5", CALL.plus(CALL), 1, Stop.END));
    }

    @Test
    void the_text_of_two_calls_around_a_tool_is_separated_by_a_blank_line() {
        model.then(List.of("A"), wantsTools(new Text("A"), search("t1"))).then(List.of("B"), end("B"));

        useCase.answer(ask("Pourquoi ?"), listener);

        assertThat(listener.text).hasToString("A\n\nB");
    }

    @Test
    void the_text_blocks_of_one_call_are_separated_and_the_first_text_of_the_answer_is_not_preceded_by_anything() {
        model.thenBlocks(end("ABC"), List.of(List.of("A", "A2"), List.of("B"), List.of("C")));

        useCase.answer(ask("Pourquoi ?"), listener);

        assertThat(listener.text).hasToString("AA2\n\nB\n\nC");
    }

    @Test
    void a_call_without_text_adds_no_separator() {
        model.then(wantsTools(search("t1"))).then(wantsTools(search("t2"))).then(List.of("Seul."), end("Seul."));

        useCase.answer(ask("Pourquoi ?"), listener);

        assertThat(listener.text).hasToString("Seul.");
    }

    @Test
    void the_alive_signal_of_the_model_reaches_the_listener() {
        model.thenAlive(end("ok"));

        useCase.answer(ask("Pourquoi ?"), listener);

        assertThat(listener.alive).isEqualTo(1);
    }

    @Test
    void the_calls_of_one_reply_run_in_order_and_come_back_in_a_single_message() {
        model.then(wantsTools(search("t1"), new ToolUse("t2", "list_mam_research", "{}")))
                .then(end("fin"));

        useCase.answer(ask("Pourquoi ?"), listener);

        assertThat(listener.tools).containsExactly("search_items=Recherche d'items…",
                "list_mam_research=Liste des recherches du MAM…");
        List<ModelBlock> results = model.requests.get(1).messages().getLast().blocks();
        assertThat(results).extracting(block -> ((ToolResult) block).toolUseId()).containsExactly("t1", "t2");
        assertThat(listener.done.getFirst().toolCalls()).isEqualTo(2);
    }

    @Test
    void every_tool_has_its_french_label() {
        assertThat(AssistantUseCase.label("search_items")).isEqualTo("Recherche d'items…");
        assertThat(AssistantUseCase.label("list_alternate_recipes")).isEqualTo("Liste des recettes alternatives…");
        assertThat(AssistantUseCase.label("list_mam_research")).isEqualTo("Liste des recherches du MAM…");
        assertThat(AssistantUseCase.label("plan_production")).isEqualTo("Calcul d'un plan…");
        assertThat(AssistantUseCase.label("factory_machines")).isEqualTo("Lecture des machines…");
        assertThat(AssistantUseCase.label("autre")).isEqualTo("Outil autre…");
    }

    @Test
    void a_failing_tool_gives_its_error_text_to_the_model_not_to_the_user() {
        model.then(wantsTools(new ToolUse("t1", "plan_production", "{\"tier\":5}"))).then(List.of("Désolé."), end("Désolé."));

        useCase.answer(ask("Pourquoi ?"), listener);

        ToolResult result = (ToolResult) model.requests.get(1).messages().getLast().blocks().getFirst();
        assertThat(result.error()).isTrue();
        assertThat(result.text()).contains("- tier : argument inconnu");
        assertThat(listener.text).hasToString("Désolé.");
        assertThat(listener.done).hasSize(1);
    }

    @Test
    void an_unknown_tool_and_unreadable_arguments_are_errors_for_the_model() {
        model.then(wantsTools(new ToolUse("t1", "format_disk", "{}"), new ToolUse("t2", "search_items", "{pas du json"),
                        new ToolUse("t3", "search_items", "[1]"), new ToolUse("t4", "list_mam_research", "")))
                .then(end("ok"));

        useCase.answer(ask("Pourquoi ?"), listener);

        List<ModelBlock> results = model.requests.get(1).messages().getLast().blocks();
        assertThat(results).hasSize(4);
        ToolResult unknown = (ToolResult) results.get(0);
        assertThat(unknown.error()).isTrue();
        assertThat(unknown.text()).isEqualTo("Outil inconnu : format_disk");
        assertThat(((ToolResult) results.get(1)).error()).isTrue();
        assertThat(((ToolResult) results.get(1)).text()).startsWith("Arguments illisibles");
        assertThat(((ToolResult) results.get(2)).error()).isTrue();
        assertThat(((ToolResult) results.get(3)).error()).as("arguments vides : un objet vide").isFalse();
        assertThat(listener.tools).hasSize(4);
        assertThat(listener.tools.getFirst()).isEqualTo("format_disk=Outil format_disk…");
    }

    @Test
    void six_tool_rounds_then_a_last_call_without_tools() {
        for (int i = 0; i < 6; i++) {
            model.then(wantsTools(search("t" + i)));
        }
        model.then(end("Voici ce que j'ai."));

        useCase.answer(ask("Pourquoi ?"), listener);

        assertThat(model.requests).hasSize(7);
        assertThat(model.requests.subList(0, 6)).allSatisfy(request -> assertThat(request.toolsEnabled()).isTrue());
        assertThat(model.requests.get(6).toolsEnabled()).isFalse();
        assertThat(model.requests.get(6).tools()).as("les outils restent déclarés, pour le cache").hasSize(5);
        assertThat(listener.tools).hasSize(6);
        assertThat(listener.done).containsExactly(new Done("claude-sonnet-5-5",
                new Usage(700, 70, 35, 140), 6, Stop.END));
    }

    @Test
    void a_model_that_asks_for_tools_when_it_may_not_ends_the_answer_instead() {
        for (int i = 0; i < 6; i++) {
            model.then(wantsTools(search("t" + i)));
        }
        model.then(wantsTools(search("t6")));

        useCase.answer(ask("Pourquoi ?"), listener);

        assertThat(model.requests).hasSize(7);
        assertThat(listener.tools).hasSize(6);
        assertThat(listener.done.getFirst().stop()).isEqualTo(Stop.END);
        assertThat(listener.done.getFirst().toolCalls()).isEqualTo(6);
    }

    @Test
    void a_reply_that_stops_on_tools_without_any_tool_call_ends_the_answer() {
        model.then(new ModelReply(List.of(new Text("Rien à appeler.")), Stop.TOOL_USE, CALL));

        useCase.answer(ask("Pourquoi ?"), listener);

        assertThat(model.requests).hasSize(1);
        assertThat(listener.done.getFirst().stop()).isEqualTo(Stop.END);
    }

    @Test
    void the_requests_already_sent_keep_their_messages() {
        model.then(wantsTools(search("t1"))).then(end("ok"));

        useCase.answer(ask("Pourquoi ?"), listener);

        assertThat(model.requests.get(0).messages()).hasSize(1);
        assertThat(model.requests.get(1).messages()).hasSize(3);
        assertThat(model.requests.get(1).system()).isEqualTo(model.requests.get(0).system());
        assertThat(model.requests.get(1).tools()).extracting(ToolDefinition::name)
                .isEqualTo(model.requests.get(0).tools().stream().map(ToolDefinition::name).toList());
    }

    @Test
    void a_cut_or_refused_answer_is_reported_as_such() {
        model.then(new ModelReply(List.of(new Text("Début")), Stop.MAX_TOKENS, CALL));
        useCase.answer(ask("Pourquoi ?"), listener);
        assertThat(listener.done.getFirst().stop()).isEqualTo(Stop.MAX_TOKENS);

        RecordingListener refusing = new RecordingListener();
        model.then(new ModelReply(List.of(), Stop.REFUSAL, CALL));
        useCase.answer(ask("Pourquoi ?"), refusing);
        assertThat(refusing.done.getFirst().stop()).isEqualTo(Stop.REFUSAL);
    }

    // --- Interruption et erreurs du fournisseur

    @Test
    void a_client_that_already_left_gets_no_call_at_all() {
        RecordingListener gone = new RecordingListener(() -> true);

        useCase.answer(ask("Pourquoi ?"), gone);

        assertThat(model.requests).isEmpty();
        assertThat(gone.done).isEmpty();
    }

    @Test
    void a_client_that_leaves_during_a_call_gets_no_tool_no_new_call_and_no_done() {
        model.then(wantsTools(search("t1")));
        RecordingListener leaving = new RecordingListener(() -> model.requests.size() >= 1);

        useCase.answer(ask("Pourquoi ?"), leaving);

        assertThat(leaving.tools).isEmpty();
        assertThat(model.requests).hasSize(1);
        assertThat(leaving.done).isEmpty();
    }

    @Test
    void a_client_that_leaves_between_two_tools_stops_the_second_and_the_next_call() {
        model.then(wantsTools(search("t1"), search("t2")));
        RecordingListener[] holder = new RecordingListener[1];
        holder[0] = new RecordingListener(() -> holder[0].tools.size() >= 1);

        useCase.answer(ask("Pourquoi ?"), holder[0]);

        assertThat(holder[0].tools).hasSize(1);
        assertThat(model.requests).hasSize(1);
        assertThat(holder[0].done).isEmpty();
    }

    @Test
    void a_client_that_leaves_before_the_end_gets_no_done() {
        model.then(end("Fin"));
        RecordingListener leaving = new RecordingListener(() -> model.requests.size() >= 1);

        useCase.answer(ask("Pourquoi ?"), leaving);

        assertThat(leaving.done).isEmpty();
    }

    @Test
    void a_provider_error_goes_up_to_the_adapter_without_a_done() {
        ModelException error = new ModelException(ModelException.Kind.OVERLOADED, "surcharge");
        model.then(wantsTools(search("t1"))).thenFail(error);

        assertThatThrownBy(() -> useCase.answer(ask("Pourquoi ?"), listener)).isSameAs(error);
        assertThat(listener.done).isEmpty();
        assertThat(listener.failed).as("l'usage des appels finis avant l'erreur").containsExactly(CALL);
    }

    @Test
    void an_error_on_the_first_call_reports_a_zero_usage() {
        model.thenFail(new ModelException(ModelException.Kind.UNREACHABLE, "muet"));

        assertThatThrownBy(() -> useCase.answer(ask("Pourquoi ?"), listener)).isInstanceOf(ModelException.class);

        assertThat(listener.failed).containsExactly(Usage.ZERO);
    }

    @Test
    void a_refused_question_does_not_report_a_failure() {
        refused(ask(" "));

        assertThat(listener.failed).isEmpty();
    }

    // --- Le prompt

    @Test
    void the_system_prompt_tells_the_model_about_resource_caps_the_consumed_column_and_the_unknown_mam_research() {
        assertThat(AssistantUseCase.SYSTEM_PROMPT)
                .contains("Sans plafond de ressources")
                .contains("toutes les ressources de la carte")
                .contains("« Consommé »").contains("minimum").contains("plafond prudent")
                .contains("recherches du MAM").contains("jamais une recherche comme manquante");
    }

}
