package com.satisfactorycopilot.app.api;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** En-tête du document OpenAPI (D-27) : les conventions communes à tous les endpoints. */
@Configuration(proxyBeanMethods = false)
public class OpenApiConfig {

    static final String DESCRIPTION = """
            Planificateur de production pour Satisfactory.

            - Unités : pièces/min pour un item SOLID, m³/min pour un item LIQUID ou GAS (champ `form`).
            - Identifiants : ceux du jeu, indépendants de la langue (`Desc_Plastic_C`, `Recipe_Plastic_C`…).
            - Noms : dans la langue configurée côté serveur (`copilot.game-data.locale`).
            - Nombres bruts, sans arrondi d'affichage : le front formate.
            - Erreurs en `application/problem+json` (RFC 9457), `type` = `/problems/<code>`.
            - Limite v1 : les recherches du MAM ne sont jamais débloquées ; un item qui en dépend répond 422.
            """;

    @Bean
    OpenAPI copilotOpenApi() {
        return new OpenAPI().info(new Info().title("Satisfactory Copilot").version("v1").description(DESCRIPTION));
    }
}
