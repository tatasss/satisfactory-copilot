package com.satisfactorycopilot.app.api;

import com.satisfactorycopilot.app.api.dto.FieldErrorDto;
import com.satisfactorycopilot.app.api.dto.BottleneckDto;
import com.satisfactorycopilot.app.api.dto.ItemDto;
import com.satisfactorycopilot.app.api.dto.PlanResponse;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * Schémas OpenAPI des erreurs, pour la documentation seulement (revue Opus) : {@code ProblemDetail} y apparaissait
 * avec un champ {@code properties} fantôme, alors que ses extensions sont à plat dans le JSON réel. Ces records
 * décrivent le JSON tel qu'{@link ApiExceptionHandler} l'écrit ; ils ne sont jamais instanciés.
 */
final class ProblemSchemas {

    private ProblemSchemas() {
    }

    @Schema(name = "InvalidRequestProblem",
            description = "400 : type /problems/invalid-request ou /problems/unknown-reference")
    record InvalidRequestProblem(
            @Schema(example = "/problems/invalid-request") String type,
            @Schema(example = "Requête invalide") String title,
            @Schema(example = "400") int status,
            String detail,
            @Schema(example = "/api/plans") String instance,
            @Schema(description = "Champs fautifs, en chemin JSON ; vide si le corps est illisible dans son ensemble")
            List<FieldErrorDto> errors) {
    }

    @Schema(name = "InfeasibleProblem", description = "422 : type /problems/infeasible-plan")
    record InfeasibleProblem(
            @Schema(allowableValues = "/problems/infeasible-plan") String type,
            @Schema(example = "Plan impossible") String title,
            @Schema(example = "422") int status,
            @Schema(description = "Explication en français", example = "Objectif atteignable à 63 %.") String detail,
            @Schema(example = "/api/plans") String instance,
            @Schema(description = "UNREACHABLE : diagnostic avant le LP ; LP_INFEASIBLE : plafonds ou surplus interdits",
                    allowableValues = {"UNREACHABLE", "LP_INFEASIBLE"})
            String reason,
            @Schema(description = "λ, plus grande fraction uniforme des objectifs atteignable ; 0 si rien n'est utilisable")
            double scale,
            List<BottleneckDto> bottlenecks,
            @Schema(description = "Objectifs inatteignables (UNREACHABLE)") List<ItemDto> unreachableTargets,
            @Schema(description = "Items sans source dont ils dépendent (UNREACHABLE)") List<ItemDto> missingSources,
            @Schema(description = "Plan à λ × objectifs, au schéma de la réponse 200 ; null si λ = 0", nullable = true)
            PlanResponse partialPlan) {
    }

    @Schema(name = "UnboundedProblem", description = "422 : type /problems/unbounded-plan, en mode MAXIMISE seulement")
    record UnboundedProblem(
            @Schema(allowableValues = "/problems/unbounded-plan") String type,
            @Schema(example = "Production illimitée") String title,
            @Schema(example = "422") int status,
            @Schema(description = "Explication en français, avec le conseil du mode FIXED") String detail,
            @Schema(example = "/api/plans") String instance,
            @Schema(description = "Objectifs que rien ne limite : ils ne consomment aucune ressource plafonnable")
            List<ItemDto> unboundedTargets) {
    }

    @Schema(name = "PayloadTooLargeProblem", description = "413 : type /problems/payload-too-large")
    record PayloadTooLargeProblem(
            @Schema(example = "/problems/payload-too-large") String type,
            @Schema(example = "Corps trop volumineux") String title,
            @Schema(example = "413") int status,
            @Schema(example = "Le relevé d'usine dépasse 16 Mo.") String detail,
            @Schema(example = "/api/factory-reports") String instance) {
    }

    @Schema(name = "AssistantUnavailableProblem", description = "503 : type /problems/assistant-unavailable, aucune clé API")
    record AssistantUnavailableProblem(
            @Schema(example = "/problems/assistant-unavailable") String type,
            @Schema(example = "Assistant indisponible") String title,
            @Schema(example = "503") int status,
            @Schema(example = "L'assistant n'est pas configuré : aucune clé API (variable ANTHROPIC_API_KEY).")
            String detail,
            @Schema(example = "/api/assistant/messages") String instance) {
    }

    @Schema(name = "AssistantBusyProblem", description = "429 : type /problems/assistant-busy, trop de questions simultanées")
    record AssistantBusyProblem(
            @Schema(example = "/problems/assistant-busy") String type,
            @Schema(example = "Assistant occupé") String title,
            @Schema(example = "429") int status,
            @Schema(example = "Une question est déjà en cours. Réessayez quand elle sera finie.") String detail,
            @Schema(example = "/api/assistant/messages") String instance) {
    }

    @Schema(name = "InternalErrorProblem", description = "500 : type /problems/internal-error, sans détail interne")
    record InternalErrorProblem(
            @Schema(example = "/problems/internal-error") String type,
            @Schema(example = "Erreur interne") String title,
            @Schema(example = "500") int status,
            String detail,
            String instance) {
    }
}
