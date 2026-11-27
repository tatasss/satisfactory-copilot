package com.satisfactorycopilot.app.api;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;

import java.util.List;

/**
 * CORS de l'API pour le front Angular (D-27) : {@code /api/**}, GET, POST et OPTIONS, sans identifiants.
 * <p>
 * Filtre de servlet plutôt que configuration MVC : Spring MVC n'ajoute ses en-têtes CORS qu'une fois le contrôleur
 * choisi, si bien qu'un 415 (Content-Type refusé avant ce choix) partait sans eux et que le navigateur n'en montrait
 * qu'une erreur CORS opaque (revue Opus). Le filtre les pose sur toutes les réponses, erreurs comprises.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(CorsConfig.CorsProperties.class)
public class CorsConfig {

    /** @param allowedOrigins origines autorisées, {@code http://localhost:4200} par défaut */
    @ConfigurationProperties("copilot.cors")
    public record CorsProperties(@DefaultValue("http://localhost:4200") List<String> allowedOrigins) {
    }

    @Bean
    FilterRegistrationBean<CorsFilter> corsFilter(CorsProperties properties) {
        CorsConfiguration cors = new CorsConfiguration();
        cors.setAllowedOrigins(properties.allowedOrigins());
        cors.setAllowedMethods(List.of("GET", "POST", "OPTIONS"));
        cors.addAllowedHeader(CorsConfiguration.ALL);
        cors.setAllowCredentials(false);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", cors);

        FilterRegistrationBean<CorsFilter> registration = new FilterRegistrationBean<>(new CorsFilter(source));
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return registration;
    }
}
