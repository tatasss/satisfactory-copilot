package com.satisfactorycopilot.app.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * Extensions du ProblemDetail 422 {@code /problems/infeasible-plan} (D-22).
 *
 * @param reason             {@code UNREACHABLE} (diagnostic avant le LP) ou {@code LP_INFEASIBLE}
 * @param scale              λ, la plus grande fraction uniforme des objectifs atteignable ; 0 si rien n'est utilisable
 * @param bottlenecks        contraintes qui bornent λ
 * @param unreachableTargets objectifs inatteignables (UNREACHABLE)
 * @param missingSources     items sans source dont ils dépendent (UNREACHABLE)
 * @param partialPlan        plan à λ × objectifs, au schéma de la réponse 200 ; {@code null} si λ = 0
 * @param detail             explication en français
 */
public record InfeasibleDto(String reason, double scale, List<BottleneckDto> bottlenecks,
                            List<ItemDto> unreachableTargets, List<ItemDto> missingSources,
                            PlanResponse partialPlan, String detail) {

    /**
     * @param kind {@code CAP} : plafond d'extraction saturé ; {@code FORBIDDEN_SURPLUS} : item qui ne peut pas rester
     *             en surplus
     */
    public record BottleneckDto(
            @Schema(description = "Valeurs de Bottleneck.Kind du solveur ; OpenApiContractTest vérifie la liste",
                    allowableValues = {"CAP", "FORBIDDEN_SURPLUS"})
            String kind,
            ItemDto item) {
    }
}
