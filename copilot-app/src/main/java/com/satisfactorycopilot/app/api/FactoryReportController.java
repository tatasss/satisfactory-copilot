package com.satisfactorycopilot.app.api;

import com.satisfactorycopilot.app.api.dto.FactoryReportDto;
import com.satisfactorycopilot.app.api.dto.FactorySnapshotDto;
import com.satisfactorycopilot.app.factory.FactoryReportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Tableau de bord d'une usine à partir d'un relevé de sauvegarde (D-114, D-115, D-121). */
@RestController
@RequestMapping("/api/factory-reports")
public class FactoryReportController {

    private static final String EXAMPLE_400 = """
            {
              "type": "/problems/invalid-request",
              "title": "Requête invalide",
              "status": 400,
              "detail": "La requête enfreint une ou plusieurs règles.",
              "instance": "/api/factory-reports",
              "errors": [{"field": "machines[0].clock", "message": "doit être dans ]0 ; 2,5], reçu 0.0"}]
            }
            """;

    private static final String EXAMPLE_413 = """
            {
              "type": "/problems/payload-too-large",
              "title": "Corps trop volumineux",
              "status": 413,
              "detail": "Le relevé d'usine dépasse 16 Mo.",
              "instance": "/api/factory-reports"
            }
            """;

    private final FactoryReportService service;

    public FactoryReportController(FactoryReportService service) {
        this.service = service;
    }

    @Operation(summary = "Calcule le tableau de bord d'une usine",
            description = "Reçoit le relevé d'une sauvegarde (machines, inventaires, schematics achetés) et rend le bilan"
                    + " par item, les machines sous-utilisées avec leur cause, l'électricité et la progression. Les"
                    + " machines, recettes et schematics inconnus du catalogue sont ignorés et comptés. Le corps est"
                    + " limité à 16 Mo.")
    @ApiResponse(responseCode = "200", description = "Tableau de bord calculé")
    @ApiResponse(responseCode = "400", description = "Relevé invalide (`/problems/invalid-request`), champ par champ",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemSchemas.InvalidRequestProblem.class),
                    examples = @ExampleObject(name = "horloge nulle", value = EXAMPLE_400)))
    @ApiResponse(responseCode = "413", description = "Corps de plus de 16 Mo (`/problems/payload-too-large`)",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemSchemas.PayloadTooLargeProblem.class),
                    examples = @ExampleObject(name = "relevé trop gros", value = EXAMPLE_413)))
    @ApiResponse(responseCode = "500", description = "Erreur interne (`/problems/internal-error`), sans détail",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemSchemas.InternalErrorProblem.class)))
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public FactoryReportDto report(@RequestBody FactorySnapshotDto snapshot) {
        return service.report(snapshot);
    }
}
