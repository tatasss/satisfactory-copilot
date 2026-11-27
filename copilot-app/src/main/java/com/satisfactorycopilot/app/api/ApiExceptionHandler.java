package com.satisfactorycopilot.app.api;

import com.satisfactorycopilot.app.api.dto.FieldErrorDto;
import com.satisfactorycopilot.app.api.dto.InfeasibleDto;
import com.satisfactorycopilot.app.planning.InfeasiblePlanException;
import com.satisfactorycopilot.app.planning.InvalidPlanRequestException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import tools.jackson.core.JacksonException;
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
    static final URI INTERNAL_ERROR = URI.create("/problems/internal-error");

    @ExceptionHandler(InvalidPlanRequestException.class)
    ProblemDetail invalidRequest(InvalidPlanRequestException e) {
        return switch (e.kind()) {
            case INVALID_REQUEST -> withErrors(problem(HttpStatus.BAD_REQUEST, INVALID_REQUEST, "Requête invalide",
                    "La requête enfreint une ou plusieurs règles."), e.errors());
            case UNKNOWN_REFERENCE -> withErrors(problem(HttpStatus.BAD_REQUEST, UNKNOWN_REFERENCE,
                    "Référence inconnue", "La requête cite un item ou une recette que le catalogue ne connaît pas."),
                    e.errors());
        };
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

    /** Corps illisible : JSON malformé, mauvais type, propriété inconnue (D-17). */
    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(HttpMessageNotReadableException e,
                                                                  HttpHeaders headers, HttpStatusCode status,
                                                                  WebRequest request) {
        ProblemDetail problem = problem(HttpStatus.BAD_REQUEST, INVALID_REQUEST, "Requête invalide",
                "Le corps de la requête est illisible.");
        List<FieldErrorDto> errors = List.of();
        if (e.getCause() instanceof JacksonException jackson && !jackson.getPath().isEmpty()) {
            String message = jackson instanceof UnrecognizedPropertyException
                    ? "propriété inconnue"
                    : "valeur illisible ou de mauvais type";
            errors = List.of(new FieldErrorDto(path(jackson.getPath()), message));
            problem.setDetail("Le corps de la requête est illisible : " + errors.getFirst().field() + " (" + message
                    + ").");
        } else {
            problem.setDetail("Le corps de la requête est illisible : JSON malformé.");
        }
        return ResponseEntity.badRequest().body(withErrors(problem, errors));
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
