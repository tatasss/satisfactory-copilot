package com.satisfactorycopilot.app.api;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.Paths;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.parameters.RequestBody;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Détection automatique des schémas de requête par {@link OpenApiConfig#responsePropertiesRequired()} (D-107). */
class OpenApiConfigTest {

    private static Schema<?> objet(String... proprietes) {
        Schema<?> schema = new ObjectSchema();
        for (String propriete : proprietes) {
            schema.addProperty(propriete, new Schema<String>().type("string"));
        }
        return schema;
    }

    private static Schema<?> ref(String nom) {
        return new Schema<>().$ref("#/components/schemas/" + nom);
    }

    @Test
    void a_schema_reachable_from_a_request_body_through_array_items_keeps_its_own_required_fields() {
        Schema<?> requete = objet("lignes", "note");
        requete.addProperty("lignes", new ArraySchema().items(ref("LigneDto")));
        requete.setRequired(List.of("lignes"));
        Schema<?> ligne = objet("id", "quantite");
        ligne.setRequired(List.of("id"));
        Schema<?> reponse = objet("a", "b");
        Schema<?> probleme = objet("type", "detail");

        OpenAPI openApi = new OpenAPI()
                .paths(new Paths().addPathItem("/x", new PathItem().post(new Operation()
                        .requestBody(new RequestBody().content(new Content()
                                .addMediaType("application/json", new MediaType().schema(ref("RequeteDto"))))))))
                .components(new Components()
                        .addSchemas("RequeteDto", requete)
                        .addSchemas("LigneDto", ligne)
                        .addSchemas("ReponseDto", reponse)
                        .addSchemas("InfeasibleProblem", probleme));

        new OpenApiConfig().responsePropertiesRequired().customise(openApi);

        assertThat(openApi.getComponents().getSchemas().get("RequeteDto").getRequired()).containsExactly("lignes");
        assertThat(openApi.getComponents().getSchemas().get("LigneDto").getRequired()).containsExactly("id");
        assertThat(openApi.getComponents().getSchemas().get("ReponseDto").getRequired())
                .containsExactlyInAnyOrder("a", "b");
        assertThat(openApi.getComponents().getSchemas().get("InfeasibleProblem").getRequired()).isNull();
    }

    @Test
    void a_document_without_paths_marks_every_property_required() {
        OpenAPI openApi = new OpenAPI().components(new Components().addSchemas("ReponseDto", objet("a")));

        new OpenApiConfig().responsePropertiesRequired().customise(openApi);

        assertThat(openApi.getComponents().getSchemas().get("ReponseDto").getRequired()).containsExactly("a");
    }
}
