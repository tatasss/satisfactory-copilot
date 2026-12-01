package com.satisfactorycopilot.app.assistant;

import com.satisfactorycopilot.app.api.dto.AssistantRequestDto;
import com.satisfactorycopilot.app.api.dto.AssistantStatusDto;
import com.satisfactorycopilot.app.api.dto.AssistantStatusDto.AssistantModelDto;
import com.satisfactorycopilot.app.factory.FactoryReportMapper;
import com.satisfactorycopilot.application.assistant.AssistantQuestion;
import com.satisfactorycopilot.application.assistant.AssistantQuestion.Exchange;
import com.satisfactorycopilot.application.assistant.AssistantSettings;
import com.satisfactorycopilot.application.assistant.AssistantUseCase;
import com.satisfactorycopilot.application.assistant.InvalidAssistantRequestException;
import com.satisfactorycopilot.application.assistant.ModelException;
import com.satisfactorycopilot.application.catalog.CatalogSource;
import com.satisfactorycopilot.application.factory.FactoryReport;
import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.Item;
import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.domain.Recipe;
import com.satisfactorycopilot.domain.RecipeId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.concurrent.Semaphore;

/**
 * Traduit une question HTTP, contrôle ce qui doit l'être avant le flux, puis fait tourner la réponse de
 * {@link AssistantUseCase} sur un fil virtuel en l'envoyant en SSE (D-126 à D-138).
 */
public class AssistantService {

    private static final Logger LOG = LoggerFactory.getLogger(AssistantService.class);

    /** Délai de l'émetteur : une réponse à plusieurs tours d'outils dure des minutes. */
    static final long TIMEOUT_MILLIS = 10L * 60 * 1000;

    private final AssistantProperties properties;
    private final AssistantSettings settings;
    private final AssistantUseCase useCase;
    private final CatalogSource catalogSource;
    private final Semaphore slots;

    public AssistantService(AssistantProperties properties, AssistantSettings settings, AssistantUseCase useCase,
                            CatalogSource catalogSource) {
        this.properties = properties;
        this.settings = settings;
        this.useCase = useCase;
        this.catalogSource = catalogSource;
        this.slots = new Semaphore(properties.maxConcurrent());
    }

    /** Disponibilité, modèles et limites : jamais la clé (D-134). */
    public AssistantStatusDto status() {
        List<AssistantModelDto> models = properties.allowedModels().stream()
                .map(model -> new AssistantModelDto(model.id(),
                        model.name() == null || model.name().isBlank() ? model.id() : model.name()))
                .toList();
        return new AssistantStatusDto(properties.available(), settings.defaultModel(), settings.defaultEffort(), models,
                settings.allowedEfforts(), settings.maxExchanges(), settings.maxQuestionLength());
    }

    /**
     * Contrôle la question puis lance la réponse : le flux part ensuite, sans plus d'erreur HTTP possible.
     *
     * @throws AssistantUnavailableException    aucune clé API
     * @throws AssistantBusyException           trop de questions simultanées
     * @throws InvalidAssistantRequestException la demande enfreint une règle
     */
    public SseEmitter ask(AssistantRequestDto request) {
        if (!properties.available()) {
            throw new AssistantUnavailableException();
        }
        AssistantQuestion question = toQuestion(request);
        useCase.validate(question);
        if (!slots.tryAcquire()) {
            throw new AssistantBusyException();
        }
        try {
            SseEmitter emitter = new SseEmitter(TIMEOUT_MILLIS);
            SseAssistantListener listener = new SseAssistantListener(emitter);
            Thread.ofVirtual().name("assistant-answer").start(() -> run(question, listener, emitter));
            return emitter;
        } catch (RuntimeException | Error e) {
            slots.release();
            throw e;
        }
    }

    private void run(AssistantQuestion question, SseAssistantListener listener, SseEmitter emitter) {
        try {
            useCase.answer(question, listener);
        } catch (SseAssistantListener.ClientGoneException e) {
            LOG.debug("Le client est parti avant la fin de la réponse de l'assistant");
        } catch (ModelException e) {
            if (e.kind() == ModelException.Kind.BAD_REQUEST) {
                LOG.error("Requête refusée par l'API du modèle : anomalie de l'assistant", e);
            } else {
                LOG.warn("Erreur du fournisseur du modèle : {}", e.kind());
            }
            listener.error(AssistantErrors.of(e));
        } catch (RuntimeException e) {
            LOG.error("Erreur interne pendant la réponse de l'assistant", e);
            listener.error(AssistantErrors.internal());
        } finally {
            // La place est rendue à la fin de la réponse, quelle qu'en soit la cause (fin, erreur, départ, délai).
            slots.release();
            emitter.complete();
        }
    }

    private AssistantQuestion toQuestion(AssistantRequestDto request) {
        FactoryReport report = known(FactoryReportMapper.toReport(request.report()));
        List<Exchange> history = request.history() == null ? null : request.history().stream()
                .map(exchange -> exchange == null ? null : new Exchange(exchange.question(), exchange.answer()))
                .toList();
        GameCatalog catalog = catalogSource.catalog();
        return new AssistantQuestion(report, id -> itemName(catalog, id), history, request.question(),
                request.model(), request.effort());
    }

    /** Le nom de l'item dans la langue du catalogue ; son id à défaut. */
    private static String itemName(GameCatalog catalog, String id) {
        if (id == null || id.isBlank()) {
            return id;
        }
        return catalog.item(ItemId.of(id)).map(Item::name).orElse(id);
    }

    /**
     * Le rapport vient du client : ses schematics vides ou en double sont écartés (les inconnus sont déjà ignorés par
     * le plan), et on ne garde que les alternatives que le catalogue connaît, pour que le plan de l'assistant ne tombe
     * jamais sur une erreur de validation sur un champ que le modèle n'a pas envoyé.
     */
    private FactoryReport known(FactoryReport report) {
        GameCatalog catalog = catalogSource.catalog();
        FactoryReport.Progress progress = report.progress();
        List<String> alternates = new LinkedHashSet<>(progress.alternateRecipeIds()).stream()
                .filter(id -> !id.isBlank() && catalog.recipe(RecipeId.of(id)).map(Recipe::alternate).orElse(false))
                .toList();
        List<String> schematics = new LinkedHashSet<>(progress.schematicIds()).stream()
                .filter(id -> !id.isBlank()).toList();
        return new FactoryReport(report.balance(), report.underused(), report.extractors(), report.power(),
                report.unmeasured(), new FactoryReport.Progress(schematics, progress.highestTier(),
                progress.milestonesBought(), progress.milestonesTotal(), progress.mamResearchCount(), alternates),
                report.ignored());
    }
}
