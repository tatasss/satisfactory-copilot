package com.satisfactorycopilot.app.api;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.parameters.RequestBody;
import io.swagger.v3.oas.models.info.Info;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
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

    private static final String PREFIXE_REF = "#/components/schemas/";

    /**
     * Toute propriété d'un schéma de réponse est toujours présente dans le JSON (D-28) : on la déclare obligatoire,
     * pour que le client généré du front ne la type pas en facultative. Les schémas de requête, détectés
     * automatiquement (D-107) comme ceux atteints par {@code $ref} depuis le corps d'une opération, y compris
     * imbriqués, gardent leurs propres champs obligatoires (D-17). Les schémas d'erreur ({@code *Problem}) ne sont
     * pas touchés : leur contenu varie selon le cas (un 500 n'a pas de {@code detail}).
     */
    @Bean
    OpenApiCustomizer responsePropertiesRequired() {
        return openApi -> {
            if (openApi.getComponents() == null || openApi.getComponents().getSchemas() == null) {
                return;
            }
            Map<String, Schema> schemas = openApi.getComponents().getSchemas();
            Set<String> requetes = schemasDeRequete(openApi, schemas);
            // Un schéma de requête qu'une réponse renvoie aussi (le rapport d'usine) est toujours complet : tout y est obligatoire.
            requetes.removeAll(schemasDeReponse(openApi, schemas));
            schemas.forEach((name, schema) -> {
                if (requetes.contains(name) || name.endsWith("Problem") || schema.getProperties() == null) {
                    return;
                }
                schema.setRequired(new ArrayList<>(schema.getProperties().keySet()));
            });
        };
    }

    /** Noms des schémas atteints depuis le corps d'une opération, quelle que soit la méthode HTTP. */
    private static Set<String> schemasDeRequete(OpenAPI openApi, Map<String, Schema> schemas) {
        Set<String> visites = new HashSet<>();
        if (openApi.getPaths() == null) {
            return visites;
        }
        for (PathItem chemin : openApi.getPaths().values()) {
            for (Operation operation : chemin.readOperations()) {
                RequestBody corps = operation.getRequestBody();
                if (corps == null || corps.getContent() == null) {
                    continue;
                }
                for (MediaType media : corps.getContent().values()) {
                    parcourir(media.getSchema(), schemas, visites);
                }
            }
        }
        return visites;
    }

    /** Noms des schémas atteints depuis le corps d'une réponse 2xx, quelle que soit la méthode HTTP. */
    private static Set<String> schemasDeReponse(OpenAPI openApi, Map<String, Schema> schemas) {
        Set<String> visites = new HashSet<>();
        if (openApi.getPaths() == null) {
            return visites;
        }
        for (PathItem chemin : openApi.getPaths().values()) {
            for (Operation operation : chemin.readOperations()) {
                if (operation.getResponses() == null) {
                    continue;
                }
                operation.getResponses().forEach((code, reponse) -> {
                    if (code.startsWith("2") && reponse.getContent() != null) {
                        reponse.getContent().values().forEach(media -> parcourir(media.getSchema(), schemas, visites));
                    }
                });
            }
        }
        return visites;
    }

    /** Suit les {@code $ref} d'un schéma, récursivement, sans repasser par un schéma déjà visité (cycles). */
    private static void parcourir(Schema<?> schema, Map<String, Schema> schemas, Set<String> visites) {
        if (schema == null) {
            return;
        }
        String ref = schema.get$ref();
        if (ref != null && ref.startsWith(PREFIXE_REF)) {
            String nom = ref.substring(PREFIXE_REF.length());
            if (visites.add(nom)) {
                parcourir(schemas.get(nom), schemas, visites);
            }
        }
        if (schema.getProperties() != null) {
            schema.getProperties().values().forEach(propriete -> parcourir(propriete, schemas, visites));
        }
        parcourir(schema.getItems(), schemas, visites);
        if (schema.getAdditionalProperties() instanceof Schema<?> valeurs) {
            parcourir(valeurs, schemas, visites);
        }
        for (List<Schema> composition : Arrays.asList(schema.getAllOf(), schema.getOneOf(), schema.getAnyOf())) {
            if (composition != null) {
                composition.forEach(element -> parcourir(element, schemas, visites));
            }
        }
    }
}
