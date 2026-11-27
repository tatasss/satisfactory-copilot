package com.satisfactorycopilot.app.catalog;

import jakarta.validation.constraints.Pattern;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Emplacement des fichiers Docs du jeu (D-24).
 *
 * @param docsDir dossier {@code CommunityResources/Docs} ; il doit contenir {@code en-US.json} et
 *                {@code <locale>.json}. Vide par défaut : {@link StartupCatalogSource} le signale avec un message
 *                qui donne la correction, plutôt que la validation générique de Spring.
 * @param locale  langue des noms, qui est aussi le nom du fichier localisé ({@code fr} → {@code fr.json})
 */
@Validated
@ConfigurationProperties(GameDataProperties.PREFIX)
public record GameDataProperties(
        @DefaultValue("") String docsDir,
        @DefaultValue("fr")
        @Pattern(regexp = "[A-Za-z]{2,3}(-[A-Za-z0-9]{2,8})*",
                message = "doit être une étiquette de langue, par exemple fr ou en-US")
        String locale) {

    public static final String PREFIX = "copilot.game-data";
    public static final String DOCS_DIR = PREFIX + ".docs-dir";
    public static final String LOCALE = PREFIX + ".locale";
}
