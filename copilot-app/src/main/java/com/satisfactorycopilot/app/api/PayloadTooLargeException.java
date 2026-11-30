package com.satisfactorycopilot.app.api;

/** Le corps d'une requête dépasse la limite de son endpoint ; traduit en 413 par {@link ApiExceptionHandler}. */
class PayloadTooLargeException extends RuntimeException {

    private final long maxBytes;

    PayloadTooLargeException(long maxBytes) {
        super("corps au-delà de " + maxBytes + " octets");
        this.maxBytes = maxBytes;
    }

    long maxBytes() {
        return maxBytes;
    }
}
