package com.satisfactorycopilot.application.planning;

import java.util.List;

/** La demande de plan enfreint une règle (D-17) ; chaque adaptateur la traduit (400 pour le REST, D-22). */
public class InvalidPlanQueryException extends RuntimeException {

    /** Les deux familles d'erreurs de la demande. */
    public enum Kind {
        /** Forme ou valeur interdite : liste vide, doublon, débit hors bornes, palier hors [0, 9]… */
        INVALID_REQUEST,
        /** Item ou recette inconnus du catalogue, ou recette qui n'est pas une alternative. */
        UNKNOWN_REFERENCE
    }

    private final Kind kind;
    private final transient List<FieldError> errors;

    public InvalidPlanQueryException(Kind kind, List<FieldError> errors) {
        super(kind + " " + errors);
        this.kind = kind;
        this.errors = List.copyOf(errors);
    }

    public Kind kind() {
        return kind;
    }

    public List<FieldError> errors() {
        return errors;
    }
}
