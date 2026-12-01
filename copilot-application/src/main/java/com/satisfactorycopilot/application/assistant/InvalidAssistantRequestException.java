package com.satisfactorycopilot.application.assistant;

import com.satisfactorycopilot.application.planning.FieldError;

import java.util.List;

/** La question enfreint une règle, constatée avant tout appel au modèle (D-133, D-138). */
public class InvalidAssistantRequestException extends RuntimeException {

    public enum Kind {
        /** Modèle, effort ou question non permis. */
        INVALID_REQUEST,
        /** L'historique ne laisse plus de place à la question : « Nouvelle conversation ». */
        CONVERSATION_TOO_LONG
    }

    private final Kind kind;
    private final transient List<FieldError> errors;

    public InvalidAssistantRequestException(Kind kind, List<FieldError> errors) {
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
