package com.satisfactorycopilot.app.api;

import com.satisfactorycopilot.app.api.dto.MamTreeDto;
import com.satisfactorycopilot.application.catalog.CatalogQueries;
import com.satisfactorycopilot.application.catalog.CatalogSource;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/mam-research")
public class MamResearchController {

    private final CatalogSource catalogSource;

    public MamResearchController(CatalogSource catalogSource) {
        this.catalogSource = catalogSource;
    }

    /** Les recherches du MAM proposées, groupées par arbre (D-95, D-96). */
    @Operation(summary = "Liste les recherches du MAM que mamResearchIds peut cocher, groupées par arbre",
            description = "Seulement les recherches hors FICSMAS qui débloquent au moins une recette de production."
                    + " Une recherche cochée ne débloque pas celles qui la précèdent dans son arbre (D-94).")
    @ApiResponse(responseCode = "200", description = "OK")
    @ApiResponse(responseCode = "500", description = "Erreur interne (`/problems/internal-error`), sans détail",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemSchemas.InternalErrorProblem.class)))
    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    public List<MamTreeDto> mamResearch() {
        return new CatalogQueries(catalogSource).mamResearch().stream().map(MamTreeDto::of).toList();
    }
}
