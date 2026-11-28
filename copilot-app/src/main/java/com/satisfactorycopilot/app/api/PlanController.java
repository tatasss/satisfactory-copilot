package com.satisfactorycopilot.app.api;

import com.satisfactorycopilot.app.api.dto.PlanRequestDto;
import com.satisfactorycopilot.app.api.dto.PlanResponse;
import com.satisfactorycopilot.app.planning.PlanningService;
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

/** Calcul d'un plan de production (D-17, D-19, D-71 à D-73). */
@RestController
@RequestMapping("/api/plans")
public class PlanController {

    private static final String EXAMPLE_400 = """
            {
              "type": "/problems/invalid-request",
              "title": "Requête invalide",
              "status": 400,
              "detail": "La requête enfreint une ou plusieurs règles.",
              "instance": "/api/plans",
              "errors": [{"field": "targets[0].ratePerMinute", "message": "doit être > 0, reçu 0.0"}]
            }
            """;

    private static final String EXAMPLE_422 = """
            {
              "type": "/problems/infeasible-plan",
              "title": "Plan impossible",
              "status": 422,
              "detail": "Objectif inatteignable : aucun surplus de Résidus de pétrole lourd n'est permis.",
              "instance": "/api/plans",
              "reason": "LP_INFEASIBLE",
              "scale": 0.0,
              "bottlenecks": [{"kind": "FORBIDDEN_SURPLUS",
                               "item": {"id": "Desc_HeavyOilResidue_C", "name": "Résidus de pétrole lourd", "form": "LIQUID"}}],
              "unreachableTargets": [],
              "missingSources": [],
              "partialPlan": null
            }
            """;

    private static final String EXAMPLE_422_UNBOUNDED = """
            {
              "type": "/problems/unbounded-plan",
              "title": "Production illimitée",
              "status": 422,
              "detail": "Rien ne limite la production de Eau : elle ne consomme aucune ressource plafonnable. Demander un débit en mode FIXED.",
              "instance": "/api/plans",
              "unboundedTargets": [{"id": "Desc_Water_C", "name": "Eau", "form": "LIQUID"}]
            }
            """;

    private final PlanningService planningService;

    public PlanController(PlanningService planningService) {
        this.planningService = planningService;
    }

    @Operation(summary = "Calcule un plan de production",
            description = "Minimise les ressources pondérées par leur rareté sur la carte. Les sous-produits sont"
                    + " envoyés à l'AWESOME Sink ; un item non sinkable (tout fluide) ne peut pas rester en surplus."
                    + " En mode FIXED, les objectifs sont des débits ; en MAXIMISE, des proportions, et le plan est le"
                    + " plus grand multiple (scale) que les plafonds permettent. resourceLimits plafonne l'extraction"
                    + " des sources libres (GET /api/resources) dans les deux modes.")
    @ApiResponse(responseCode = "200", description = "Plan trouvé")
    @ApiResponse(responseCode = "400", description = "Requête invalide (`/problems/invalid-request`) ou référence"
            + " inconnue (`/problems/unknown-reference`)",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemSchemas.InvalidRequestProblem.class),
                    examples = @ExampleObject(name = "débit nul", value = EXAMPLE_400)))
    @ApiResponse(responseCode = "422", description = "Objectif impossible (`/problems/infeasible-plan`) : `scale`"
            + " donne la fraction atteignable, `partialPlan` le plan à cette fraction (null si 0). En MAXIMISE, rien"
            + " ne limite la production (`/problems/unbounded-plan`) : aucun plan, `unboundedTargets` nomme les"
            + " objectifs qui ne consomment aucune ressource plafonnable (eau, énergie quantique)",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(oneOf = {ProblemSchemas.InfeasibleProblem.class,
                            ProblemSchemas.UnboundedProblem.class}),
                    examples = {@ExampleObject(name = "surplus interdit", value = EXAMPLE_422),
                            @ExampleObject(name = "production illimitée", value = EXAMPLE_422_UNBOUNDED)}))
    @ApiResponse(responseCode = "500", description = "Erreur interne (`/problems/internal-error`), sans détail",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemSchemas.InternalErrorProblem.class)))
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public PlanResponse plan(@RequestBody PlanRequestDto request) {
        return planningService.plan(request);
    }
}
