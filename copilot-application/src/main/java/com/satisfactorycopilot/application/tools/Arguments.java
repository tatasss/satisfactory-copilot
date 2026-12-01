package com.satisfactorycopilot.application.tools;

import com.satisfactorycopilot.application.planning.FieldError;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Lecture des arguments JSON d'un outil, sans faire confiance au client : un type inattendu ou un argument inconnu
 * devient une {@link FieldError}, que l'outil renvoie avec les erreurs des règles (D-63). Les chemins sont ceux de la
 * {@link com.satisfactorycopilot.application.planning.PlanQuery} (D-64).
 */
final class Arguments {

    private final List<FieldError> errors = new ArrayList<>();

    List<FieldError> errors() {
        return errors;
    }

    /** Signale tout argument hors de {@code allowed} : une faute de frappe ne doit pas passer inaperçue. */
    void rejectUnknown(Map<String, Object> args, Set<String> allowed, String prefix) {
        args.keySet().stream().filter(key -> !allowed.contains(key)).sorted()
                .forEach(key -> errors.add(new FieldError(prefix + key, "argument inconnu")));
    }

    String string(Object value, String path) {
        if (value == null || value instanceof String) {
            return (String) value;
        }
        errors.add(new FieldError(path, "doit être une chaîne"));
        return null;
    }

    /**
     * Un nombre JSON en {@code Double}. Un mauvais type donne {@code null} avec l'erreur : les erreurs de lecture sont
     * rapportées seules, avant toute règle, si bien que « obligatoire » n'est pas répété.
     */
    Double number(Object value, String path) {
        if (value == null || value instanceof Number) {
            return value == null ? null : ((Number) value).doubleValue();
        }
        errors.add(new FieldError(path, "doit être un nombre"));
        return null;
    }

    Integer integer(Object value, String path) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number number && number.doubleValue() == Math.rint(number.doubleValue())
                && Math.abs(number.doubleValue()) <= Integer.MAX_VALUE) {
            return number.intValue();
        }
        errors.add(new FieldError(path, "doit être un entier"));
        return null;
    }

    /** Une liste JSON ; {@code null} si absente ou d'un autre type (avec l'erreur). */
    List<?> list(Object value, String path) {
        if (value == null || value instanceof List<?>) {
            return (List<?>) value;
        }
        errors.add(new FieldError(path, "doit être une liste"));
        return null;
    }

    /** Un objet JSON ; {@code null} s'il est nul ou d'un autre type (avec l'erreur). */
    @SuppressWarnings("unchecked")
    Map<String, Object> object(Object value, String path) {
        if (value instanceof Map<?, ?>) {
            return (Map<String, Object>) value;
        }
        if (value != null) {
            errors.add(new FieldError(path, "doit être un objet"));
        }
        return null;
    }
}
