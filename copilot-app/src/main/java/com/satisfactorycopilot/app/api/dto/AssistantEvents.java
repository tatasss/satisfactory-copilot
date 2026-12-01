package com.satisfactorycopilot.app.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Données des événements de {@code POST /api/assistant/messages} (D-138) : le nom de l'événement SSE est le champ
 * {@code event:}, ces records sont le JSON de son champ {@code data:}.
 */
public final class AssistantEvents {

    private AssistantEvents() {
    }

    /**
     * Événement {@code text} : un morceau de la réponse, à ajouter au texte déjà reçu.
     *
     * @param delta le morceau de texte
     */
    @Schema(name = "AssistantTextEvent", description = "Événement `text` : un morceau de la réponse, en markdown")
    public record TextEvent(String delta) {
    }

    /**
     * Événement {@code tool} : le modèle appelle un outil.
     *
     * @param name  nom de l'outil
     * @param label texte français à montrer
     */
    @Schema(name = "AssistantToolEvent", description = "Événement `tool` : le modèle appelle un outil")
    public record ToolEvent(
            @Schema(example = "plan_production") String name,
            @Schema(description = "Texte français à montrer pendant l'appel", example = "Calcul d'un plan…")
            String label) {
    }

    /**
     * Tokens consommés par une réponse, tous appels compris.
     *
     * @param input      entrée hors cache
     * @param cacheRead  entrée lue dans le cache
     * @param cacheWrite entrée écrite dans le cache
     * @param output     sortie
     */
    @Schema(name = "AssistantUsageDto",
            description = "Tokens consommés par la réponse, tous les appels au modèle compris")
    public record UsageDto(long input, long cacheRead, long cacheWrite, long output) {
    }

    /**
     * Événement {@code done} : la réponse est finie, c'est le dernier événement d'un flux sans erreur.
     *
     * @param model     modèle utilisé
     * @param usage     tokens consommés
     * @param toolCalls outils appelés
     * @param stop      fin de la réponse
     */
    @Schema(name = "AssistantDoneEvent", description = "Événement `done` : la réponse est finie")
    public record DoneEvent(
            @Schema(example = "claude-sonnet-5-5") String model,
            UsageDto usage,
            @Schema(description = "Nombre d'outils appelés") int toolCalls,
            @Schema(description = "END : réponse finie. MAX_TOKENS : réponse coupée. REFUSAL : le modèle a refusé de"
                    + " répondre", allowableValues = {"END", "MAX_TOKENS", "REFUSAL"})
            String stop) {
    }

    /**
     * Événement {@code error} : le flux s'arrête sur une erreur ; le texte déjà reçu reste.
     *
     * @param type       {@code /problems/assistant-*}, ou {@code /problems/internal-error}
     * @param title      titre français
     * @param detail     message français à montrer
     * @param retryAfter secondes avant de réessayer, si le fournisseur les donne
     * @param retryable  vrai si l'utilisateur peut réessayer la même question
     * @param usage      tokens consommés par les appels finis avant l'erreur ; {@code null} s'il n'y en a pas
     */
    @Schema(name = "AssistantErrorEvent",
            description = "Événement `error` : le flux s'arrête sur une erreur ; le texte déjà reçu reste")
    public record ErrorEvent(
            @Schema(description = "`/problems/assistant-key-refused`, `-credit-exhausted`, `-spend-limit`,"
                    + " `-rate-limited`, `-overloaded`, `-unreachable`, ou `/problems/internal-error`")
            String type,
            String title,
            String detail,
            @Schema(description = "Secondes avant de réessayer, si le fournisseur les donne ; sinon null",
                    nullable = true)
            Integer retryAfter,
            @Schema(description = "Vrai si l'utilisateur peut réessayer la même question") boolean retryable,
            @Schema(description = "Tokens consommés par les appels au modèle terminés avant l'erreur ; null si aucun",
                    nullable = true)
            UsageDto usage) {
    }
}
