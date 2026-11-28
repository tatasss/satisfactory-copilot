package com.satisfactorycopilot.app.api;

import com.satisfactorycopilot.app.api.dto.AlternateRecipeDto;
import com.satisfactorycopilot.app.api.dto.ItemDto;
import com.satisfactorycopilot.app.api.dto.ItemRateDto;
import com.satisfactorycopilot.app.api.dto.MachineRefDto;
import com.satisfactorycopilot.application.catalog.CatalogSource;
import com.satisfactorycopilot.application.catalog.NameOrder;
import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.Recipe;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Recettes alternatives à cocher dans le formulaire (D-23). */
@RestController
@RequestMapping("/api/alternate-recipes")
public class AlternateRecipeController {

    private final CatalogSource catalogSource;

    public AlternateRecipeController(CatalogSource catalogSource) {
        this.catalogSource = catalogSource;
    }

    /** Les recettes alternatives (jamais synthétiques), triées par nom puis par id. */
    @Operation(summary = "Liste les recettes alternatives, triées par nom")
    @ApiResponse(responseCode = "200", description = "OK")
    @ApiResponse(responseCode = "500", description = "Erreur interne (`/problems/internal-error`), sans détail",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemSchemas.InternalErrorProblem.class)))
    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    public List<AlternateRecipeDto> alternateRecipes() {
        GameCatalog catalog = catalogSource.catalog();
        return catalog.recipes().stream()
                .filter(Recipe::alternate)
                .map(recipe -> toDto(catalog, recipe))
                .sorted(NameOrder.of(catalogSource.locale(), AlternateRecipeDto::name, AlternateRecipeDto::id))
                .toList();
    }

    private static AlternateRecipeDto toDto(GameCatalog catalog, Recipe recipe) {
        // Le catalogue garantit l'intégrité référentielle : orElseThrow ne peut échouer que sur un bug.
        List<ItemRateDto> outputs = recipe.productRates().stream()
                .map(rate -> new ItemRateDto(ItemDto.of(catalog.item(rate.item()).orElseThrow()),
                        rate.rate().perMinute()))
                .toList();
        return new AlternateRecipeDto(recipe.id().value(), recipe.name(),
                MachineRefDto.of(catalog.machine(recipe.machine()).orElseThrow()), outputs);
    }
}
