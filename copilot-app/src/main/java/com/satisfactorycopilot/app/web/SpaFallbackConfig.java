package com.satisfactorycopilot.app.web;

import org.springframework.boot.autoconfigure.web.WebProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.resource.PathResourceResolver;

import java.io.IOException;
import java.util.Locale;
import java.util.Set;

/**
 * Fallback SPA (D-52) : un chemin du front Angular sans fichier statique correspondant renvoie {@code index.html},
 * pour que le routeur d'Angular le traite (lien direct, rechargement de la page).
 * <p>
 * Le fallback vit dans la résolution des ressources statiques, et non dans un contrôleur : les contrôleurs passent
 * donc avant lui, et un fichier présent est toujours servi tel quel. Les emplacements restent ceux de
 * {@code spring.web.resources.static-locations} ({@code file:/app/static/} dans l'image). Cette configuration passe
 * avant celle de Spring Boot, qui n'enregistre plus alors son propre gestionnaire pour {@code /**}.
 */
@Configuration(proxyBeanMethods = false)
@Order(Ordered.HIGHEST_PRECEDENCE)
class SpaFallbackConfig implements WebMvcConfigurer {

    static final String INDEX = "index.html";

    /** Premiers segments servis par le back-end, casse ignorée : une URL inconnue y garde son 404 au lieu du front. */
    private static final Set<String> BACKEND_SEGMENTS = Set.of("api", "actuator", "v3", "swagger-ui");

    private final String[] staticLocations;

    SpaFallbackConfig(WebProperties webProperties) {
        this.staticLocations = webProperties.getResources().getStaticLocations();
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/**")
                .addResourceLocations(staticLocations)
                // Revalidation à chaque chargement (304 si inchangé) : un index.html périmé pointerait, après un
                // redéploiement, vers des fichiers hachés qui n'existent plus.
                .setCacheControl(CacheControl.noCache())
                .resourceChain(false)
                .addResolver(new IndexFallbackResolver());
    }

    /**
     * Fichier demandé s'il existe, sinon {@code index.html} pour un chemin du front : dernier segment sans extension
     * et premier segment hors de {@link #BACKEND_SEGMENTS}.
     */
    private static final class IndexFallbackResolver extends PathResourceResolver {

        @Override
        protected Resource getResource(String resourcePath, Resource location) throws IOException {
            Resource resource = super.getResource(resourcePath, location);
            if (resource != null || !isFrontRoute(resourcePath)) {
                return resource;
            }
            return super.getResource(INDEX, location);
        }

        private static boolean isFrontRoute(String resourcePath) {
            int slash = resourcePath.indexOf('/');
            String firstSegment = slash < 0 ? resourcePath : resourcePath.substring(0, slash);
            String lastSegment = resourcePath.substring(resourcePath.lastIndexOf('/') + 1);
            return !BACKEND_SEGMENTS.contains(firstSegment.toLowerCase(Locale.ROOT)) && !lastSegment.contains(".");
        }
    }
}
