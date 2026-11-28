package com.satisfactorycopilot.app.catalog;

import com.satisfactorycopilot.application.catalog.CatalogSource;
import com.satisfactorycopilot.application.catalog.DocsDirectoryCatalogSource;
import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.domain.Rate;
import com.satisfactorycopilot.gamedata.MapMaxima;

import java.util.Locale;
import java.util.Map;

/**
 * Implémentation v1 de {@link CatalogSource} : lit les propriétés Spring et délègue le chargement à
 * {@link DocsDirectoryCatalogSource} (D-24, D-64). Tout problème fait échouer le démarrage : pas de repli silencieux
 * vers l'anglais.
 */
public final class StartupCatalogSource implements CatalogSource {

    /** Fichier de structure du jeu, toujours lu : il porte les recettes ; les noms localisés viennent en surcharge. */
    static final String STRUCTURE_FILE = DocsDirectoryCatalogSource.STRUCTURE_FILE;

    static final DocsDirectoryCatalogSource.Settings SETTINGS = new DocsDirectoryCatalogSource.Settings(
            GameDataProperties.DOCS_DIR,
            "propriété " + GameDataProperties.DOCS_DIR,
            "propriété " + GameDataProperties.LOCALE,
            "Faire pointer " + GameDataProperties.DOCS_DIR
                    + " (ou la variable d'environnement SATISFACTORY_DOCS_DIR) sur le dossier CommunityResources/Docs"
                    + " de l'installation du jeu, qui contient en-US.json.",
            "Choisir dans " + GameDataProperties.LOCALE + " une langue dont le fichier existe dans ce dossier"
                    + " (par exemple fr pour fr.json, en-US pour en-US.json).");

    private final DocsDirectoryCatalogSource delegate;

    public StartupCatalogSource(GameDataProperties properties) {
        this(properties, MapMaxima.load());
    }

    /** @param mapMaxima table des maxima ; les tests y passent une table incomplète */
    StartupCatalogSource(GameDataProperties properties, Map<ItemId, Rate> mapMaxima) {
        this.delegate = new DocsDirectoryCatalogSource(properties.docsDir(), properties.locale(), mapMaxima, SETTINGS);
    }

    @Override
    public GameCatalog catalog() {
        return delegate.catalog();
    }

    @Override
    public Map<ItemId, Rate> mapMaxima() {
        return delegate.mapMaxima();
    }

    @Override
    public Locale locale() {
        return delegate.locale();
    }
}
