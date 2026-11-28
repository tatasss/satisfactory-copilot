package com.satisfactorycopilot.app.catalog;

import com.satisfactorycopilot.application.catalog.CatalogSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Branche le port {@link CatalogSource} sur son implémentation v1, chargée au démarrage (D-24). */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(GameDataProperties.class)
public class CatalogConfiguration {

    @Bean
    CatalogSource catalogSource(GameDataProperties properties) {
        return new StartupCatalogSource(properties);
    }
}
