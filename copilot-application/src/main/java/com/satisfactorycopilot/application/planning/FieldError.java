package com.satisfactorycopilot.application.planning;

/**
 * Erreur sur un champ d'une demande de plan (D-22, D-64).
 *
 * @param field   chemin du champ, par exemple {@code targets[0].ratePerMinute} ; les deux adaptateurs nomment leurs
 *                champs comme la {@link PlanQuery}, si bien qu'une erreur se lit de la même façon partout
 * @param message explication en français
 */
public record FieldError(String field, String message) {
}
