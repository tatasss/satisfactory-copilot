package com.satisfactorycopilot.app.assistant;

/** Le nombre de questions simultanées est atteint : traduit en 429 par {@code ApiExceptionHandler}. */
public class AssistantBusyException extends RuntimeException {

    public AssistantBusyException() {
        super("assistant occupé : trop de questions simultanées");
    }
}
