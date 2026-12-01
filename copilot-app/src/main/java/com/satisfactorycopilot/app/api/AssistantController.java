package com.satisfactorycopilot.app.api;

import com.satisfactorycopilot.app.api.dto.AssistantEvents;
import com.satisfactorycopilot.app.api.dto.AssistantRequestDto;
import com.satisfactorycopilot.app.api.dto.AssistantStatusDto;
import com.satisfactorycopilot.app.assistant.AssistantService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** Assistant de « Mon usine » : état, puis questions en flux SSE (D-126 à D-138). */
@RestController
@RequestMapping("/api/assistant")
public class AssistantController {

    private final AssistantService service;

    public AssistantController(AssistantService service) {
        this.service = service;
    }

    @Operation(summary = "État de l'assistant",
            description = "Dit si une clé API est configurée, donne les modèles et efforts permis et les limites. Ne"
                    + " renvoie jamais la clé.")
    @ApiResponse(responseCode = "200", description = "OK")
    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    public AssistantStatusDto status() {
        return service.status();
    }

    @Operation(summary = "Pose une question sur l'usine",
            description = "Reçoit le rapport d'usine, l'historique et la question, et répond en `text/event-stream`."
                    + " Les erreurs de la requête sont des réponses HTTP avant le flux. Ensuite, des événements :"
                    + " `text` (un morceau de la réponse, `AssistantTextEvent`), `tool` (un outil est appelé,"
                    + " `AssistantToolEvent`), puis `done` (`AssistantDoneEvent`) ou `error` (`AssistantErrorEvent`),"
                    + " qui termine le flux. Le corps est limité à 16 Mo.")
    @ApiResponse(responseCode = "200", description = "Flux d'événements SSE",
            content = @Content(mediaType = MediaType.TEXT_EVENT_STREAM_VALUE, schema = @Schema(oneOf = {
                    AssistantEvents.TextEvent.class, AssistantEvents.ToolEvent.class, AssistantEvents.DoneEvent.class,
                    AssistantEvents.ErrorEvent.class})))
    @ApiResponse(responseCode = "400", description = "Requête invalide (`/problems/invalid-request`) ou conversation"
            + " trop longue (`/problems/conversation-too-long`)",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemSchemas.InvalidRequestProblem.class)))
    @ApiResponse(responseCode = "413", description = "Corps de plus de 16 Mo (`/problems/payload-too-large`)",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemSchemas.PayloadTooLargeProblem.class)))
    @ApiResponse(responseCode = "429", description = "Trop de questions simultanées (`/problems/assistant-busy`)",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemSchemas.AssistantBusyProblem.class)))
    @ApiResponse(responseCode = "503", description = "Aucune clé API (`/problems/assistant-unavailable`)",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemSchemas.AssistantUnavailableProblem.class)))
    @PostMapping(path = "/messages", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = {MediaType.TEXT_EVENT_STREAM_VALUE, MediaType.APPLICATION_PROBLEM_JSON_VALUE})
    public ResponseEntity<SseEmitter> messages(@RequestBody AssistantRequestDto request) {
        SseEmitter emitter = service.ask(request);
        // nginx ne doit pas mettre le flux en mémoire tampon (D-131).
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).header("X-Accel-Buffering", "no")
                .body(emitter);
    }
}
