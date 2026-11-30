package com.satisfactorycopilot.application.factory;

import java.util.List;

/**
 * Relevé d'usine, indépendant du protocole et de la bibliothèque qui lit la sauvegarde (D-114). Types bruts,
 * {@code null} permis : {@link FactorySnapshotValidator} refuse ce qui est faux.
 *
 * @param schematicIds schematics achetés lus dans la sauvegarde ; un id inconnu du catalogue est ignoré et compté (D-121)
 * @param machines     les machines de l'usine, au plus {@link FactorySnapshotValidator#MAX_MACHINES}
 */
public record FactorySnapshot(List<String> schematicIds, List<SnapshotMachine> machines) {
}
