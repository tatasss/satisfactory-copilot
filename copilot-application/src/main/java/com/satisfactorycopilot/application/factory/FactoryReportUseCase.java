package com.satisfactorycopilot.application.factory;

import com.satisfactorycopilot.application.catalog.CatalogSource;

import java.util.Objects;

/**
 * Tableau de bord d'une usine (D-114, D-115) : valide le {@link FactorySnapshot} reçu puis en calcule le
 * {@link FactoryReport}. Partagé par les adaptateurs entrants comme {@code PlanningUseCase} ; seul le REST l'appelle en
 * v1 (D-121).
 * <p>
 * Un élément que le catalogue ne connaît pas (recette, machine, schematic) n'est jamais une erreur : il est ignoré et
 * compté dans {@link FactoryReport#ignored()} (D-121).
 */
public class FactoryReportUseCase {

    /**
     * Productivité sous laquelle une machine est dite arrêtée ou sous-utilisée (D-115) : 95 %. Une machine qui tourne
     * à plein mesure rarement 100 % exactement (cycle en cours au bord de la fenêtre de 300 s).
     */
    public static final double UNDERUSE_THRESHOLD = 0.95;

    private final CatalogSource catalogSource;

    public FactoryReportUseCase(CatalogSource catalogSource) {
        this.catalogSource = catalogSource;
    }

    /**
     * @throws InvalidFactorySnapshotException si le relevé est mal formé (les ids inconnus ne le sont pas)
     */
    public FactoryReport report(FactorySnapshot snapshot) {
        FactorySnapshot checked = FactorySnapshotValidator.validate(Objects.requireNonNull(snapshot, "snapshot"));
        return new ReportComputation(catalogSource.catalog(), catalogSource.locale(), checked).run();
    }
}
