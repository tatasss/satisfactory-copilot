package com.satisfactorycopilot.app.api.dto;

/**
 * Erreur sur un champ de la requête (D-22).
 *
 * @param field   chemin JSON du champ, par exemple {@code targets[0].ratePerMinute}
 * @param message explication en français
 */
public record FieldErrorDto(String field, String message) {
}
