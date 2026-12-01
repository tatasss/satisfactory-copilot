package com.satisfactorycopilot.app.api;

/** Le corps d'une requête dépasse la limite de son endpoint ; traduit en 413 par {@link ApiExceptionHandler}. */
class PayloadTooLargeException extends RuntimeException {

    private final long maxBytes;
    private final String subject;

    /** @param subject ce qui dépasse, en tête de la phrase du détail : « Le relevé d'usine » */
    PayloadTooLargeException(long maxBytes, String subject) {
        super("corps au-delà de " + maxBytes + " octets");
        this.maxBytes = maxBytes;
        this.subject = subject;
    }

    String subject() {
        return subject;
    }

    long maxBytes() {
        return maxBytes;
    }
}
