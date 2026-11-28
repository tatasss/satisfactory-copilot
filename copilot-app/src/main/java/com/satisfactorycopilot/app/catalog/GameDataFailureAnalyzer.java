package com.satisfactorycopilot.app.catalog;

import com.satisfactorycopilot.application.catalog.CatalogUnavailableException;
import org.springframework.boot.diagnostics.AbstractFailureAnalyzer;
import org.springframework.boot.diagnostics.FailureAnalysis;

/** Affiche en français, au démarrage, pourquoi les données du jeu n'ont pas pu être chargées et comment corriger (D-24). */
public class GameDataFailureAnalyzer extends AbstractFailureAnalyzer<CatalogUnavailableException> {

    @Override
    protected FailureAnalysis analyze(Throwable rootFailure, CatalogUnavailableException cause) {
        return new FailureAnalysis(cause.getMessage(), cause.action(), cause);
    }
}
