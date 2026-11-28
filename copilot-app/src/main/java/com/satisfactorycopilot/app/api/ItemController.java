package com.satisfactorycopilot.app.api;

import com.satisfactorycopilot.app.api.dto.ItemDto;
import com.satisfactorycopilot.application.catalog.CatalogSource;
import com.satisfactorycopilot.application.catalog.NameOrder;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Liste des items pour l'autocomplétion du formulaire (D-23). */
@RestController
@RequestMapping("/api/items")
public class ItemController {

    private final CatalogSource catalogSource;

    public ItemController(CatalogSource catalogSource) {
        this.catalogSource = catalogSource;
    }

    /** Tous les items du catalogue, ressources brutes comprises, triés par nom puis par id. */
    @Operation(summary = "Liste tous les items, ressources brutes comprises, triés par nom")
    @ApiResponse(responseCode = "200", description = "OK")
    @ApiResponse(responseCode = "500", description = "Erreur interne (`/problems/internal-error`), sans détail",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemSchemas.InternalErrorProblem.class)))
    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    public List<ItemDto> items() {
        return catalogSource.catalog().items().stream()
                .map(ItemDto::of)
                .sorted(NameOrder.of(catalogSource.locale(), ItemDto::name, ItemDto::id))
                .toList();
    }
}
