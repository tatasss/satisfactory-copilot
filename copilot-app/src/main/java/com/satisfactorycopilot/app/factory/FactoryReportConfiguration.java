package com.satisfactorycopilot.app.factory;

import com.satisfactorycopilot.application.catalog.CatalogSource;
import com.satisfactorycopilot.application.factory.FactoryReportUseCase;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Le cas d'usage n'a aucune annotation Spring : il est déclaré ici comme bean (D-26). */
@Configuration(proxyBeanMethods = false)
public class FactoryReportConfiguration {

    @Bean
    FactoryReportUseCase factoryReportUseCase(CatalogSource catalogSource) {
        return new FactoryReportUseCase(catalogSource);
    }

    @Bean
    FactoryReportService factoryReportService(FactoryReportUseCase useCase) {
        return new FactoryReportService(useCase);
    }
}
