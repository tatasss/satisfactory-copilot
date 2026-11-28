package com.satisfactorycopilot.application.catalog;

/**
 * Les données du jeu ne peuvent pas être chargées au démarrage (D-24). Porte, en français, la description du
 * problème et la correction à apporter ; {@link GameDataFailureAnalyzer} les affiche telles quelles.
 */
public class CatalogUnavailableException extends RuntimeException {

    private final String action;

    public CatalogUnavailableException(String description, String action) {
        this(description, action, null);
    }

    public CatalogUnavailableException(String description, String action, Throwable cause) {
        super(description, cause);
        this.action = action;
    }

    /** La correction proposée à l'utilisateur. */
    public String action() {
        return action;
    }
}
