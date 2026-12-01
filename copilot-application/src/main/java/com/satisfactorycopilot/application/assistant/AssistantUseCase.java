package com.satisfactorycopilot.application.assistant;

import com.satisfactorycopilot.application.assistant.AssistantListener.Done;
import com.satisfactorycopilot.application.assistant.AssistantQuestion.Exchange;
import com.satisfactorycopilot.application.assistant.InvalidAssistantRequestException.Kind;
import com.satisfactorycopilot.application.planning.FieldError;
import com.satisfactorycopilot.application.tools.CopilotTools;
import com.satisfactorycopilot.application.tools.ToolDefinition;
import com.satisfactorycopilot.application.tools.ToolOutcome;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Répond à une question sur une usine (D-126 à D-138) : contrôle la demande, fait le condensé du rapport, appelle le
 * modèle avec les outils du copilote et les exécute tant qu'il en demande, dans la limite de tours des réglages. Sans
 * état, sans HTTP : le texte, les outils et la fin vont à l'{@link AssistantListener}, les erreurs du fournisseur
 * ({@link ModelException}) remontent à l'adaptateur entrant.
 */
public class AssistantUseCase {

    /** Le prompt fixe ; le condensé de l'usine le suit. */
    public static final String SYSTEM_PROMPT = String.join(String.valueOf((char) 10),
            "Tu es l'assistant de diagnostic de Satisfactory Copilot, pour l'usine décrite par le condensé"
                    + " ci-dessous.",
            "- Tu réponds en français, de façon concise, en markdown simple (listes, tableaux courts), sans HTML. Tu écris"
                    + " les nombres à la française (virgule décimale) et les productivités et horloges en pourcentage.",
            "- Tu n'inventes aucun chiffre : tu cites ceux du condensé ou ceux d'un outil, avec leur unité.",
            "- Pour proposer une correction chiffrée, tu appelles plan_production : il suit la progression du"
                    + " joueur, tu n'as ni palier ni recherche à lui donner. Pour le détail des machines d'un groupe"
                    + " du condensé (G1, G2…), tu appelles factory_machines.",
            "- Tu dis quand une information manque, par exemple la pureté des nœuds (la production des extracteurs"
                    + " n'est pas lue) ou le carburant des générateurs (non lu).",
            "- Sans plafond de ressources (resourceLimits), plan_production suppose toutes les ressources de la carte"
                    + " disponibles : tu le dis dans ta réponse.",
            "- Dans le bilan, la colonne « Consommé » d'une ressource brute est un minimum de ce que le joueur"
                    + " extrait : tu peux la donner comme plafond prudent à plan_production, à condition de le dire.",
            "- Tu ne sais pas quelles recherches du MAM sont faites (seul leur nombre est connu) : tu le dis, et tu ne"
                    + " conseilles jamais une recherche comme manquante.",
            "- Tu ne parles que de l'usine et du jeu.");

    /** Fin d'un texte d'historique trop long : ce qui dépasse n'est pas envoyé au modèle. */
    private static final String TRUNCATION = " […]";

    /** Deux sauts de ligne : sépare deux blocs de texte de la réponse. */
    private static final String PARAGRAPH_BREAK = String.valueOf((char) 10).repeat(2);

    private static final Logger LOG = LoggerFactory.getLogger(AssistantUseCase.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final TypeReference<Map<String, Object>> OBJECT = new TypeReference<>() {
    };

    private final LanguageModel model;
    private final CopilotTools tools;
    private final AssistantSettings settings;

    public AssistantUseCase(LanguageModel model, CopilotTools tools, AssistantSettings settings) {
        this.model = model;
        this.tools = tools;
        this.settings = settings;
    }

    /**
     * @throws InvalidAssistantRequestException si la demande enfreint une règle : aucun appel n'a eu lieu
     * @throws ModelException                   erreur du fournisseur, à traduire par l'adaptateur
     */
    public void answer(AssistantQuestion question, AssistantListener listener) {
        validate(question);
        String digest = digest(question);
        String modelId = question.model() != null ? question.model() : settings.defaultModel();
        String effort = question.effort() != null ? question.effort() : settings.defaultEffort();
        String system = SYSTEM_PROMPT + (char) 10 + (char) 10
                + digest;
        List<ToolDefinition> definitions = AssistantTools.forSave(tools, question.report());
        Map<String, ToolDefinition> byName = new LinkedHashMap<>();
        definitions.forEach(definition -> byName.put(definition.name(), definition));

        List<ModelMessage> messages = new ArrayList<>();
        for (Exchange exchange : question.history() == null ? List.<Exchange>of() : question.history()) {
            // L'API refuse un bloc de texte vide : l'échange est omis (réponse refusée ou coupée sans texte).
            if (exchange.question().isBlank() || exchange.answer().isBlank()) {
                continue;
            }
            messages.add(ModelMessage.user(truncated(exchange.question())));
            messages.add(ModelMessage.assistant(truncated(exchange.answer())));
        }
        messages.add(ModelMessage.user(question.question()));

        ModelReply.Usage usage = ModelReply.Usage.ZERO;
        AnswerText text = new AnswerText(listener);
        try {
            int toolCalls = 0;
            int rounds = 0;
            while (!listener.cancelled()) {
                // Au-delà des tours permis, le dernier appel ne peut plus appeler d'outil (D-133).
                boolean toolsEnabled = rounds < settings.maxToolRounds();
                text.newCall();
                ModelReply reply = model.stream(new ModelRequest(modelId, effort, settings.maxOutputTokens(), system,
                        definitions, toolsEnabled, messages), text);
                usage = usage.plus(reply.usage());
                List<ModelBlock.ToolUse> calls = reply.blocks().stream().filter(ModelBlock.ToolUse.class::isInstance)
                        .map(ModelBlock.ToolUse.class::cast).toList();
                if (reply.stop() != ModelReply.Stop.TOOL_USE || !toolsEnabled || calls.isEmpty()) {
                    if (!listener.cancelled()) {
                        listener.done(new Done(modelId, usage, toolCalls, finalStop(reply.stop())));
                    }
                    return;
                }
                List<ModelBlock> results = new ArrayList<>();
                for (ModelBlock.ToolUse call : calls) {
                    if (listener.cancelled()) {
                        return;
                    }
                    listener.tool(call.name(), label(call.name()));
                    results.add(run(call, byName));
                    toolCalls++;
                }
                // La réponse complète, réflexion comprise, est rejouée sans retouche dans le même tour.
                messages.add(new ModelMessage(ModelMessage.Role.ASSISTANT, reply.blocks()));
                messages.add(new ModelMessage(ModelMessage.Role.USER, results));
                rounds++;
            }
        } catch (RuntimeException e) {
            // L'adaptateur joint le coût des appels déjà finis à son événement d'erreur (M-2).
            listener.failed(usage);
            throw e;
        }
    }

    /**
     * Le texte de toute la réponse : un nouveau bloc de texte, ou un nouvel appel au modèle, qui suit du texte déjà
     * envoyé commence par un saut de paragraphe, pour que « A » puis « B » n'arrivent pas en « AB ».
     */
    private static final class AnswerText implements ModelListener {
        private final ModelListener target;
        private boolean sent;
        private boolean newBlock;

        AnswerText(ModelListener target) {
            this.target = target;
        }

        void newCall() {
            newBlock = true;
        }

        @Override
        public void text(String delta) {
            if (newBlock && sent) {
                target.text(PARAGRAPH_BREAK);
            }
            newBlock = false;
            sent = true;
            target.text(delta);
        }

        @Override
        public void textBlockStart() {
            newBlock = true;
            target.textBlockStart();
        }

        @Override
        public void alive() {
            target.alive();
        }
    }

    /** Un texte d'historique plus long que la limite est coupé, début gardé, et se termine par {@link #TRUNCATION}. */
    private String truncated(String text) {
        int max = settings.maxHistoryTextLength();
        if (text.length() <= max) {
            return text;
        }
        int keep = Math.max(0, max - TRUNCATION.length());
        // Ne pas couper une paire de substitution en deux.
        if (keep > 0 && Character.isHighSurrogate(text.charAt(keep - 1))) {
            keep--;
        }
        return text.substring(0, keep) + TRUNCATION;
    }

    private static String digest(AssistantQuestion question) {
        return FactoryDigest.of(question.report(), question.itemName(), question.recipeName());
    }

    /** Un arrêt sur outils qu'on ne peut pas honorer est une fin de réponse. */
    private static ModelReply.Stop finalStop(ModelReply.Stop stop) {
        return stop == ModelReply.Stop.TOOL_USE ? ModelReply.Stop.END : stop;
    }

    /** Texte français montré pendant qu'un outil tourne. */
    static String label(String tool) {
        return switch (tool) {
            case "search_items" -> "Recherche d'items…";
            case "list_alternate_recipes" -> "Liste des recettes alternatives…";
            case "list_mam_research" -> "Liste des recherches du MAM…";
            case "plan_production" -> "Calcul d'un plan…";
            case "factory_machines" -> "Lecture des machines…";
            default -> "Outil " + tool + "…";
        };
    }

    /** Exécute un appel d'outil ; toute erreur est un résultat en erreur rendu au modèle, jamais à l'utilisateur. */
    private ModelBlock run(ModelBlock.ToolUse call, Map<String, ToolDefinition> byName) {
        ToolDefinition tool = byName.get(call.name());
        if (tool == null) {
            return new ModelBlock.ToolResult(call.id(), "Outil inconnu : " + call.name(), true);
        }
        Map<String, Object> args;
        try {
            args = call.inputJson() == null || call.inputJson().isBlank() ? Map.of()
                    : JSON.readValue(call.inputJson(), OBJECT);
        } catch (JacksonException e) {
            return new ModelBlock.ToolResult(call.id(),
                    "Arguments illisibles : un objet JSON est attendu pour " + call.name() + ".", true);
        }
        if (args == null) {
            return new ModelBlock.ToolResult(call.id(),
                    "Arguments illisibles : un objet JSON est attendu pour " + call.name() + ".", true);
        }
        try {
            ToolOutcome outcome = tool.handler().apply(args);
            return new ModelBlock.ToolResult(call.id(), outcome.text(), outcome.error());
        } catch (RuntimeException e) {
            // Les outils se protègent déjà (CopilotTools.guarded) : ceci ne garde que la boucle d'une anomalie.
            LOG.error("Erreur interne pendant l'outil {} de l'assistant", call.name(), e);
            return new ModelBlock.ToolResult(call.id(), "Erreur interne du serveur.", true);
        }
    }

    // --- Contrôles avant tout appel

    private static void checkHistoryText(List<FieldError> errors, String field, String text) {
        if (text == null) {
            errors.add(new FieldError(field, "est obligatoire"));
        }
    }

    /**
     * Les contrôles de {@link #answer}, seuls : l'adaptateur entrant les fait avant d'ouvrir son flux, pour répondre par
     * une erreur HTTP plutôt que par un événement.
     *
     * @throws InvalidAssistantRequestException si la demande enfreint une règle
     */
    public void validate(AssistantQuestion question) {
        List<FieldError> errors = new ArrayList<>();
        if (question.model() != null && !settings.allowedModels().contains(question.model())) {
            errors.add(new FieldError("model", "modèle non permis : " + question.model() + " (permis : "
                    + String.join(", ", settings.allowedModels()) + ")"));
        }
        if (question.effort() != null && !settings.allowedEfforts().contains(question.effort())) {
            errors.add(new FieldError("effort", "effort non permis : " + question.effort() + " (permis : "
                    + String.join(", ", settings.allowedEfforts()) + ")"));
        }
        String text = question.question();
        if (text == null || text.isBlank()) {
            errors.add(new FieldError("question", "est obligatoire"));
        } else if (text.length() > settings.maxQuestionLength()) {
            errors.add(new FieldError("question", "dépasse " + settings.maxQuestionLength() + " caractères, reçu "
                    + text.length()));
        }
        List<Exchange> history = question.history() == null ? List.of() : question.history();
        for (int i = 0; i < history.size(); i++) {
            Exchange exchange = history.get(i);
            if (exchange == null) {
                errors.add(new FieldError("history[" + i + "]", "ne doit pas être nul"));
                continue;
            }
            checkHistoryText(errors, "history[" + i + "].question", exchange.question());
            checkHistoryText(errors, "history[" + i + "].answer", exchange.answer());
        }
        if (question.report() != null && digest(question).length()
                > settings.maxDigestLength()) {
            errors.add(new FieldError("report", "Le rapport est trop volumineux pour l'assistant."));
        }
        if (!errors.isEmpty()) {
            throw new InvalidAssistantRequestException(Kind.INVALID_REQUEST, errors);
        }
        // La question courante compte dans les échanges permis : l'historique en a un de moins au plus.
        if (history.size() >= settings.maxExchanges()) {
            throw new InvalidAssistantRequestException(Kind.CONVERSATION_TOO_LONG, List.of(new FieldError("history",
                    "Conversation trop longue : " + settings.maxExchanges() + " échanges au plus, question comprise."
                            + " Ouvrez une nouvelle conversation.")));
        }
    }
}
