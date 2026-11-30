package com.satisfactorycopilot.application.factory;

import com.satisfactorycopilot.application.planning.FieldError;

import java.util.List;

/**
 * Le relevé d'usine enfreint une règle de forme ; l'adaptateur REST la traduit en 400 {@code invalid-request}.
 * Réutilise {@link FieldError} des demandes de plan : même forme d'erreur par champ, un seul genre d'erreur ici (pas
 * de référence inconnue, D-121).
 */
public class InvalidFactorySnapshotException extends RuntimeException {

    private final transient List<FieldError> errors;

    public InvalidFactorySnapshotException(List<FieldError> errors) {
        super("relevé invalide " + errors);
        this.errors = List.copyOf(errors);
    }

    public List<FieldError> errors() {
        return errors;
    }
}
