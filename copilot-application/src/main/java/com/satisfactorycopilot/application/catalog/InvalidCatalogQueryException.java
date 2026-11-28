package com.satisfactorycopilot.application.catalog;

/** Une lecture du catalogue a reçu un paramètre invalide ; le message, en français, nomme le paramètre. */
public class InvalidCatalogQueryException extends RuntimeException {

    public InvalidCatalogQueryException(String parameter, String message) {
        super(parameter + " : " + message);
    }
}
