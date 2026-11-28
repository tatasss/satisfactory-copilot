package com.satisfactorycopilot.app.api;

import com.satisfactorycopilot.app.api.dto.ResourceDto;
import com.satisfactorycopilot.application.catalog.CatalogSource;
import com.satisfactorycopilot.application.catalog.CatalogQueries;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Sources libres plafonnables, pour la saisie des plafonds (D-74). */
@RestController
@RequestMapping("/api/resources")
public class ResourceController {

    private final CatalogSource catalogSource;

    public ResourceController(CatalogSource catalogSource) {
        this.catalogSource = catalogSource;
    }

    /** Les sources libres, dans l'ordre du catalogue, avec le maximum de la carte. */
    @Operation(summary = "Liste les ressources que resourceLimits peut plafonner, avec le maximum de la carte",
            description = "Sources libres seulement, dans l'ordre du catalogue : l'eau, produite par sa recette, n'y"
                    + " figure pas (D-09). Le maximum ne dépend pas du palier.")
    @ApiResponse(responseCode = "200", description = "OK")
    @ApiResponse(responseCode = "500", description = "Erreur interne (`/problems/internal-error`), sans détail",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemSchemas.InternalErrorProblem.class)))
    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    public List<ResourceDto> resources() {
        return new CatalogQueries(catalogSource).resources().stream().map(ResourceDto::of).toList();
    }
}
