package com.satisfactorycopilot.app;

import com.satisfactorycopilot.app.catalog.GameDataProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.TreeSet;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Contrat OpenAPI versionné (D-28) : {@code copilot-app/openapi.json} doit être identique au document servi sur
 * {@code /v3/api-docs}. Le client Angular est généré depuis ce fichier, sans lancer le back-end.
 * <p>
 * Pour régénérer le fichier après un changement d'API :
 * {@code ./mvnw -q -pl copilot-app test -Dtest=OpenApiContractTest -Dopenapi.write=true}.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class OpenApiContractTest {

    /** Chemin du contrat, relatif au dossier du module (répertoire de travail de Surefire). */
    static final Path CONTRACT = Path.of("openapi.json");

    private static final JsonMapper MAPPER = JsonMapper.builder()
            .enable(SerializationFeature.INDENT_OUTPUT)
            .build();

    @TempDir
    static Path docsDir;

    @DynamicPropertySource
    static void docs(DynamicPropertyRegistry registry) {
        registry.add(GameDataProperties.DOCS_DIR, () -> FixtureDocs.copyTo(docsDir).toString());
    }

    @LocalServerPort
    int port;

    @Test
    void the_committed_contract_matches_the_served_openapi_document() throws Exception {
        HttpResponse<String> response = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/v3/api-docs")).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200);
        String served = normalize(response.body());

        if (Boolean.getBoolean("openapi.write")) {
            Files.writeString(CONTRACT, served, StandardCharsets.UTF_8);
        }

        assertThat(Files.exists(CONTRACT))
                .as("Contrat %s absent. Régénère-le : ./mvnw -q -pl copilot-app test -Dtest=OpenApiContractTest"
                        + " -Dopenapi.write=true", CONTRACT.toAbsolutePath())
                .isTrue();
        assertThat(Files.readString(CONTRACT, StandardCharsets.UTF_8))
                .as("Le contrat commité %s ne correspond plus à l'API. Régénère-le : ./mvnw -q -pl copilot-app test"
                        + " -Dtest=OpenApiContractTest -Dopenapi.write=true, puis npm run gen:api dans copilot-web",
                        CONTRACT)
                .isEqualTo(served);
    }

    @Test
    void response_schemas_mark_every_property_required_and_request_schemas_keep_their_own() throws Exception {
        JsonNode schemas = MAPPER.readTree(HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/v3/api-docs")).build(),
                HttpResponse.BodyHandlers.ofString()).body()).get("components").get("schemas");

        assertThat(names(schemas.get("PlanResponse").get("required")))
                .containsExactlyInAnyOrder("mode", "scale", "bottlenecks", "targets", "rawResources", "byProducts",
                        "steps", "edges", "summary");
        assertThat(names(schemas.get("ItemDto").get("required"))).containsExactlyInAnyOrder("id", "name", "form");
        assertThat(names(schemas.get("PlanRequestDto").get("required"))).containsExactly("targets");
        assertThat(names(schemas.get("ResourceLimitDto").get("required")))
                .containsExactlyInAnyOrder("itemId", "ratePerMinute");
        assertThat(schemas.get("InfeasibleProblem").get("required")).isNull();
        assertThat(schemas.get("UnboundedProblem").get("required")).isNull();
        // Un type littéral par branche du oneOf du 422 : le client généré peut les distinguer.
        assertThat(names(schemas.get("InfeasibleProblem").get("properties").get("type").get("enum")))
                .containsExactly("/problems/infeasible-plan");
        assertThat(names(schemas.get("UnboundedProblem").get("properties").get("type").get("enum")))
                .containsExactly("/problems/unbounded-plan");
        JsonNode limitRate = schemas.get("ResourceLimitDto").get("properties").get("ratePerMinute");
        assertThat(limitRate.get("minimum").asDouble()).isZero();
        assertThat(limitRate.get("maximum").asDouble()).isEqualTo(1e6);
    }

    @Test
    void the_bottleneck_kinds_of_the_contract_are_those_of_the_solver() throws Exception {
        JsonNode schemas = MAPPER.readTree(HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/v3/api-docs")).build(),
                HttpResponse.BodyHandlers.ofString()).body()).get("components").get("schemas");

        assertThat(names(schemas.get("BottleneckDto").get("properties").get("kind").get("enum")))
                .containsExactly(java.util.Arrays.stream(com.satisfactorycopilot.solver.Bottleneck.Kind.values())
                        .map(Enum::name).toArray(String[]::new));
    }

    @Test
    void the_factory_report_power_block_keeps_its_own_thirteen_fields() throws Exception {
        JsonNode schemas = MAPPER.readTree(HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/v3/api-docs")).build(),
                HttpResponse.BodyHandlers.ofString()).body()).get("components").get("schemas");

        String ref = schemas.get("FactoryReportDto").get("properties").get("power").get("$ref").asString();
        assertThat(ref).isEqualTo("#/components/schemas/FactoryPowerDto");
        assertThat(schemas.get("FactoryPowerDto").get("properties")).hasSize(13);
        // Le bloc de puissance d'un plan garde le sien, distinct.
        assertThat(schemas.get("PowerDto").get("properties")).hasSize(2);
    }

    @Test
    void the_factory_report_stays_fully_required_although_the_assistant_request_carries_it() throws Exception {
        JsonNode schemas = MAPPER.readTree(HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/v3/api-docs")).build(),
                HttpResponse.BodyHandlers.ofString()).body()).get("components").get("schemas");

        assertThat(names(schemas.get("FactoryReportDto").get("required")))
                .containsExactlyInAnyOrder("balance", "underused", "extractors", "power", "unmeasured", "progress",
                        "ignored");
        assertThat(names(schemas.get("FactoryProgressDto").get("required"))).hasSize(6);
        // La requête de l'assistant garde ses propres champs obligatoires ; l'événement d'erreur les a tous.
        assertThat(names(schemas.get("AssistantRequestDto").get("required"))).containsExactlyInAnyOrder("report",
                "question");
        assertThat(names(schemas.get("AssistantErrorEvent").get("required")))
                .containsExactlyInAnyOrder("type", "title", "detail", "retryAfter", "retryable", "usage");
    }

    @Test
    void no_two_dto_records_publish_the_same_schema_name() throws Exception {
        java.util.Map<String, String> owners = new java.util.TreeMap<>();
        java.util.List<String> collisions = new java.util.ArrayList<>();
        Path dtoDir = Path.of(com.satisfactorycopilot.app.api.dto.PlanResponse.class.getProtectionDomain()
                .getCodeSource().getLocation().toURI()).resolve("com/satisfactorycopilot/app/api/dto");
        try (var files = Files.list(dtoDir)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".class")).toList()) {
                String className = "com.satisfactorycopilot.app.api.dto."
                        + file.getFileName().toString().replace(".class", "");
                Class<?> type = Class.forName(className);
                if (!type.isRecord()) {
                    continue;
                }
                var schema = type.getAnnotation(io.swagger.v3.oas.annotations.media.Schema.class);
                String name = schema == null || schema.name().isEmpty() ? type.getSimpleName() : schema.name();
                String previous = owners.put(name, type.getName());
                if (previous != null) {
                    collisions.add(name + " : " + previous + " et " + type.getName());
                }
            }
        }
        assertThat(collisions).as("Deux records publiés sous le même nom de schéma OpenAPI").isEmpty();
        assertThat(owners).containsKeys("FactoryPowerDto", "PowerDto", "SnapshotPositionDto");
    }

    private static java.util.List<String> names(JsonNode array) {
        assertThat(array).isNotNull();
        java.util.List<String> names = new java.util.ArrayList<>();
        array.forEach(name -> names.add(name.asString()));
        return names;
    }

    @Test
    void normalization_sorts_keys_recursively_drops_servers_and_keeps_array_order() {
        String normalized = normalize("""
                {"servers":[{"url":"http://localhost:1234"}],"paths":{"b":1,"a":[{"z":1,"y":2},3]},"info":{}}""");

        assertThat(normalized).isEqualTo("""
                {
                  "info" : { },
                  "paths" : {
                    "a" : [ {
                      "y" : 2,
                      "z" : 1
                    }, 3 ],
                    "b" : 1
                  }
                }
                """);
    }

    /**
     * Forme stable du document : clés triées à tous les niveaux, ordre des tableaux conservé, sans {@code servers}
     * (son URL porte le port aléatoire du test), indentation de 2 espaces et fin de ligne {@code \n}.
     */
    static String normalize(String json) {
        JsonNode root = MAPPER.readTree(json);
        if (root instanceof ObjectNode object) {
            object.remove("servers");
        }
        return MAPPER.writeValueAsString(sorted(root)).replace("\r\n", "\n") + "\n";
    }

    private static JsonNode sorted(JsonNode node) {
        if (node instanceof ObjectNode object) {
            ObjectNode copy = JsonNodeFactory.instance.objectNode();
            for (String name : new TreeSet<>(object.propertyNames())) {
                copy.set(name, sorted(object.get(name)));
            }
            return copy;
        }
        if (node instanceof ArrayNode array) {
            ArrayNode copy = JsonNodeFactory.instance.arrayNode();
            array.forEach(element -> copy.add(sorted(element)));
            return copy;
        }
        return node;
    }
}
