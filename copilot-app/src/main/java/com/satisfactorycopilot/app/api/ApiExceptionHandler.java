package com.satisfactorycopilot.app.api;

import com.satisfactorycopilot.app.api.dto.FieldErrorDto;
import com.satisfactorycopilot.app.api.dto.InfeasibleDto;
import com.satisfactorycopilot.app.assistant.AssistantBusyException;
import com.satisfactorycopilot.app.assistant.AssistantUnavailableException;
import com.satisfactorycopilot.app.planning.InfeasiblePlanException;
import com.satisfactorycopilot.app.planning.UnboundedPlanException;
import com.satisfactorycopilot.application.assistant.InvalidAssistantRequestException;
import com.satisfactorycopilot.application.factory.InvalidFactorySnapshotException;
import com.satisfactorycopilot.application.planning.FieldError;
import com.satisfactorycopilot.application.planning.InvalidPlanQueryException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import tools.jackson.core.JacksonException;
import tools.jackson.core.exc.StreamConstraintsException;
import tools.jackson.core.exc.StreamReadException;
import tools.jackson.databind.exc.UnrecognizedPropertyException;

import java.net.URI;
import java.util.List;

/**
 * Erreurs de l'API en ProblemDetail, RFC 9457 (D-22). Les {@code type} sont des URI relatives
 * {@code /problems/<code>} ; {@code title} et {@code detail} sont en français. Les exceptions propres à Spring MVC
 * (405, 415…) gardent la traduction de {@link ResponseEntityExceptionHandler}.
 */
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger LOG = LoggerFactory.getLogger(ApiExceptionHandler.class);

    static final URI INVALID_REQUEST = URI.create("/problems/invalid-request");
    static final URI UNKNOWN_REFERENCE = URI.create("/problems/unknown-reference");
    static final URI INFEASIBLE_PLAN = URI.create("/problems/infeasible-plan");
    static final URI UNBOUNDED_PLAN = URI.create("/problems/unbounded-plan");
    static final URI PAYLOAD_TOO_LARGE = URI.create("/problems/payload-too-large");
    static final URI INTERNAL_ERROR = URI.create("/problems/internal-error");
    static final URI ASSISTANT_UNAVAILABLE = URI.create("/problems/assistant-unavailable");
    static final URI ASSISTANT_BUSY = URI.create("/problems/assistant-busy");
    static final URI CONVERSATION_TOO_LONG = URI.create("/problems/conversation-too-long");

    /** Longueur maximale d'un chemin de champ renvoyé au client. */
    static final int MAX_FIELD = 100;

    @ExceptionHandler(InvalidPlanQueryException.class)
    ProblemDetail invalidRequest(InvalidPlanQueryException e) {
        return switch (e.kind()) {
            case INVALID_REQUEST -> withErrors(problem(HttpStatus.BAD_REQUEST, INVALID_REQUEST, "Requête invalide",
                    "La requête enfreint une ou plusieurs règles."), fieldErrors(e));
            case UNKNOWN_REFERENCE -> withErrors(problem(HttpStatus.BAD_REQUEST, UNKNOWN_REFERENCE,
                    "Référence inconnue", "La requête cite un item ou une recette que le catalogue ne connaît pas."),
                    fieldErrors(e));
        };
    }

    private static List<FieldErrorDto> fieldErrors(InvalidPlanQueryException e) {
        return fieldErrors(e.errors());
    }

    private static List<FieldErrorDto> fieldErrors(List<FieldError> errors) {
        return errors.stream().map(error -> new FieldErrorDto(error.field(), error.message())).toList();
    }

    /** Relevé d'usine à la forme fausse (D-121) : même forme de 400 qu'une demande de plan invalide. */
    @ExceptionHandler(InvalidFactorySnapshotException.class)
    ProblemDetail invalidSnapshot(InvalidFactorySnapshotException e) {
        return withErrors(problem(HttpStatus.BAD_REQUEST, INVALID_REQUEST, "Requête invalide",
                "La requête enfreint une ou plusieurs règles."), fieldErrors(e.errors()));
    }

    /** Question à l'assistant refusée avant tout appel (D-133, D-138) : 400, ou 400 « conversation trop longue ». */
    @ExceptionHandler(InvalidAssistantRequestException.class)
    ProblemDetail invalidAssistantRequest(InvalidAssistantRequestException e) {
        return switch (e.kind()) {
            case INVALID_REQUEST -> withErrors(problem(HttpStatus.BAD_REQUEST, INVALID_REQUEST, "Requête invalide",
                    "La requête enfreint une ou plusieurs règles."), fieldErrors(e.errors()));
            case CONVERSATION_TOO_LONG -> withErrors(problem(HttpStatus.BAD_REQUEST, CONVERSATION_TOO_LONG,
                    "Conversation trop longue", e.errors().getFirst().message()), fieldErrors(e.errors()));
        };
    }

    /** Aucune clé API : l'assistant ne répond pas (D-134). */
    @ExceptionHandler(AssistantUnavailableException.class)
    ProblemDetail assistantUnavailable(AssistantUnavailableException e) {
        return problem(HttpStatus.SERVICE_UNAVAILABLE, ASSISTANT_UNAVAILABLE, "Assistant indisponible",
                "L'assistant n'est pas configuré : aucune clé API (variable ANTHROPIC_API_KEY).");
    }

    /** Trop de questions simultanées : 429 avant le flux. */
    @ExceptionHandler(AssistantBusyException.class)
    ProblemDetail assistantBusy(AssistantBusyException e) {
        return problem(HttpStatus.TOO_MANY_REQUESTS, ASSISTANT_BUSY, "Assistant occupé",
                "Une question est déjà en cours. Réessayez quand elle sera finie.");
    }

    /** Corps au-delà de la limite de son endpoint (D-121) : 413, sans avoir lu le surplus. */
    @ExceptionHandler(PayloadTooLargeException.class)
    ProblemDetail payloadTooLarge(PayloadTooLargeException e) {
        return problem(HttpStatus.CONTENT_TOO_LARGE, PAYLOAD_TOO_LARGE, "Corps trop volumineux",
                e.subject() + " dépasse " + e.maxBytes() / (1024 * 1024) + " Mo.");
    }

    @ExceptionHandler(InfeasiblePlanException.class)
    ProblemDetail infeasible(InfeasiblePlanException e) {
        // Le message anglais du solveur n'est que journalisé (D-22).
        LOG.info("Plan impossible : {}", e.getMessage());
        InfeasibleDto infeasible = e.infeasible();
        ProblemDetail problem = problem(HttpStatus.UNPROCESSABLE_CONTENT, INFEASIBLE_PLAN, "Plan impossible",
                infeasible.detail());
        problem.setProperty("reason", infeasible.reason());
        problem.setProperty("scale", infeasible.scale());
        problem.setProperty("bottlenecks", infeasible.bottlenecks());
        problem.setProperty("unreachableTargets", infeasible.unreachableTargets());
        problem.setProperty("missingSources", infeasible.missingSources());
        problem.setProperty("partialPlan", infeasible.partialPlan());
        return problem;
    }

    /** Mode maximiser sans borne (D-73) : aucun plan, le client doit ajouter un plafond. */
    @ExceptionHandler(UnboundedPlanException.class)
    ProblemDetail unbounded(UnboundedPlanException e) {
        ProblemDetail problem = problem(HttpStatus.UNPROCESSABLE_CONTENT, UNBOUNDED_PLAN, "Production illimitée",
                e.getMessage());
        problem.setProperty("unboundedTargets", e.targets());
        return problem;
    }

    /** Corps illisible : JSON malformé, mauvais type, propriété inconnue (D-17). */
    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(HttpMessageNotReadableException e,
                                                                  HttpHeaders headers, HttpStatusCode status,
                                                                  WebRequest request) {
        ProblemDetail problem = problem(HttpStatus.BAD_REQUEST, INVALID_REQUEST, "Requête invalide",
                "Le corps de la requête est illisible.");
        List<FieldErrorDto> errors = List.of();
        Throwable cause = e.getCause();
        if (!(cause instanceof JacksonException jackson)) {
            // Corps vide, ou JSON null que le convertisseur lit comme une absence.
            problem.setDetail("Le corps de la requête est absent : un objet JSON est attendu.");
        } else if (jackson instanceof StreamConstraintsException) {
            // Testé avant StreamReadException : un nombre de 1 500 chiffres n'est pas un JSON malformé.
            problem.setDetail("Le corps de la requête dépasse les limites de lecture du JSON"
                    + " (nombre ou texte trop long, imbrication trop profonde).");
        } else if (jackson instanceof StreamReadException) {
            problem.setDetail("Le corps de la requête est illisible : JSON malformé.");
        } else if (jackson.getPath().isEmpty()) {
            problem.setDetail("Le corps de la requête doit être un objet JSON.");
        } else {
            String message = jackson instanceof UnrecognizedPropertyException
                    ? "propriété inconnue"
                    : "valeur illisible ou de mauvais type";
            errors = List.of(new FieldErrorDto(capped(path(jackson.getPath())), message));
            problem.setDetail("Le corps de la requête est illisible : " + errors.getFirst().field() + " (" + message
                    + ").");
        }
        return ResponseEntity.badRequest().body(withErrors(problem, errors));
    }

    /**
     * Erreurs levées par Spring MVC lui-même (404, 405, 406, 415…) : même contrat que les nôtres (D-22), type
     * {@code /problems/<code>}, titre et détail français, sans le message anglais de Spring.
     */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception e, Object body, HttpHeaders headers,
                                                             HttpStatusCode status, WebRequest request) {
        // Spring passe ici body = null et ne lit le ProblemDetail de l'ErrorResponse qu'ensuite : on le prend nous-mêmes.
        if (body == null && e instanceof ErrorResponse response) {
            body = response.getBody();
        }
        if (body instanceof ProblemDetail problem) {
            SpringProblem known = SpringProblem.of(status);
            problem.setType(URI.create("/problems/" + known.code()));
            problem.setTitle(known.title());
            problem.setDetail(known.detail());
        }
        return super.handleExceptionInternal(e, body, headers, status, request);
    }

    /** Traduction des statuts que Spring MVC produit seul. */
    private record SpringProblem(String code, String title, String detail) {

        static SpringProblem of(HttpStatusCode status) {
            return switch (status.value()) {
                case 404 -> new SpringProblem("not-found", "Ressource introuvable",
                        "Aucune ressource à cette adresse.");
                case 405 -> new SpringProblem("method-not-allowed", "Méthode non autorisée",
                        "Cette méthode HTTP n'est pas prise en charge à cette adresse (voir l'en-tête Allow).");
                case 406 -> new SpringProblem("not-acceptable", "Format de réponse non disponible",
                        "Les réponses sont en application/json, ou application/problem+json pour les erreurs.");
                case 415 -> new SpringProblem("unsupported-media-type", "Type de contenu non pris en charge",
                        "Le corps de la requête doit être envoyé en application/json.");
                default -> status.is5xxServerError()
                        ? new SpringProblem("internal-error", "Erreur interne", "Une erreur interne est survenue.")
                        : new SpringProblem("request-error", "Requête refusée", "La requête n'a pas pu être traitée.");
            };
        }
    }

    /** Un nom de propriété inconnue vient du client : il n'est pas renvoyé au-delà de {@link #MAX_FIELD} caractères. */
    static String capped(String field) {
        return field.length() <= MAX_FIELD ? field : field.substring(0, MAX_FIELD) + "…";
    }

    /** Toute autre anomalie, solveur compris : 500 sans trace ni message interne ; la pile est journalisée. */
    @ExceptionHandler(Exception.class)
    ProblemDetail internalError(Exception e) {
        LOG.error("Erreur interne pendant le traitement d'une requête", e);
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, INTERNAL_ERROR, "Erreur interne",
                "Une erreur interne est survenue.");
    }

    private static ProblemDetail problem(HttpStatus status, URI type, String title, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setType(type);
        problem.setTitle(title);
        return problem;
    }

    private static ProblemDetail withErrors(ProblemDetail problem, List<FieldErrorDto> errors) {
        problem.setProperty("errors", errors);
        return problem;
    }

    /** Chemin JSON d'une erreur Jackson : {@code targets[0].ratePerMinute}. */
    static String path(List<JacksonException.Reference> references) {
        StringBuilder path = new StringBuilder();
        for (JacksonException.Reference reference : references) {
            if (reference.getPropertyName() != null) {
                if (!path.isEmpty()) {
                    path.append('.');
                }
                path.append(reference.getPropertyName());
            } else if (reference.getIndex() >= 0) {
                path.append('[').append(reference.getIndex()).append(']');
            }
        }
        return path.toString();
    }
}
