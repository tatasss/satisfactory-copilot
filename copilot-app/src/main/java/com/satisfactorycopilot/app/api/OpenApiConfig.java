package com.satisfactorycopilot.app.api;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.ArrayList;
import java.util.Set;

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

    /**
     * Schémas des corps de requête : leurs champs obligatoires sont ceux de leurs {@code @Schema}, les autres restent
     * facultatifs (D-17).
     */
    static final Set<String> REQUEST_SCHEMAS = Set.of("PlanRequestDto", "TargetDto", "ResourceLimitDto");

    /**
     * Toute propriété d'un schéma de réponse est toujours présente dans le JSON (D-28) : on la déclare obligatoire,
     * pour que le client généré du front ne la type pas en facultative. Les corps de requête gardent leurs propres
     * champs obligatoires, et les schémas d'erreur ({@code *Problem}) ne sont pas touchés : leur contenu varie selon
     * le cas (un 500 n'a pas de {@code detail}).
     */
    @Bean
    OpenApiCustomizer responsePropertiesRequired() {
        return openApi -> openApi.getComponents().getSchemas().forEach((name, schema) -> {
            if (REQUEST_SCHEMAS.contains(name) || name.endsWith("Problem") || schema.getProperties() == null) {
                return;
            }
            schema.setRequired(new ArrayList<>(schema.getProperties().keySet()));
        });
    }
}
