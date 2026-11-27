package com.satisfactorycopilot.app.api;

import com.satisfactorycopilot.app.api.dto.ItemDto;
import com.satisfactorycopilot.app.catalog.CatalogSource;
import io.swagger.v3.oas.annotations.Operation;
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
    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    public List<ItemDto> items() {
        return catalogSource.catalog().items().stream()
                .map(ItemDto::of)
                .sorted(NameOrder.of(catalogSource.locale(), ItemDto::name, ItemDto::id))
                .toList();
    }
}
