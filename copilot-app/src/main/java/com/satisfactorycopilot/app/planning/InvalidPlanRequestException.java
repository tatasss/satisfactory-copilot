package com.satisfactorycopilot.app.planning;

import com.satisfactorycopilot.app.api.dto.FieldErrorDto;

import java.util.List;

/** La requête de plan enfreint une règle (D-17) ; traduite en 400 par la couche HTTP (D-22). */
public class InvalidPlanRequestException extends RuntimeException {

    /** Les deux familles de 400 du contrat. */
    public enum Kind {
        /** Forme ou valeur interdite : liste vide, doublon, débit hors bornes, palier hors [0, 9]… */
        INVALID_REQUEST,
        /** Item ou recette inconnus du catalogue, ou recette qui n'est pas une alternative. */
        UNKNOWN_REFERENCE
    }

    private final Kind kind;
    private final transient List<FieldErrorDto> errors;

    public InvalidPlanRequestException(Kind kind, List<FieldErrorDto> errors) {
        super(kind + " " + errors);
        this.kind = kind;
        this.errors = List.copyOf(errors);
    }

    public Kind kind() {
        return kind;
    }

    public List<FieldErrorDto> errors() {
        return errors;
    }
}
