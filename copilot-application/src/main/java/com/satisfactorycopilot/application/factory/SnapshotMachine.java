package com.satisfactorycopilot.application.factory;

import java.util.List;

/**
 * Une machine du relevé d'usine (D-114). Les types sont bruts ({@code String}, {@code Double}, {@code null} permis),
 * comme {@code PlanQuery} : {@link FactorySnapshotValidator} dit ce qui manque ou ce qui est faux, champ par champ.
 *
 * @param kind         {@link MachineKind} en chaîne : {@code PRODUCTION}, {@code EXTRACTION}, {@code GENERATION} ou
 *                     {@code CONSUMER}
 * @param machineId    classe de la machine ({@code Build_ConstructorMk1_C}) ; un id inconnu du catalogue est ignoré et
 *                     compté, jamais refusé (D-121)
 * @param recipeId     recette, pour {@code PRODUCTION} seulement ; {@code null} = machine sans recette
 * @param resourceItemId item extrait, pour {@code EXTRACTION} seulement (D-117) ; peut être {@code null}
 * @param clock        horloge, 1 = 100 % ({@code mCurrentPotential} absent vaut 1)
 * @param productivity productivité mesurée par le jeu sur 300 s (D-116) ; {@code null} = non mesurée
 * @param position     position dans la carte, pour retrouver la machine dans le jeu (D-118)
 * @param inputs       contenu des emplacements d'entrée (D-123)
 * @param outputs      contenu des emplacements de sortie (D-123)
 * @param capacityMW   {@code GENERATION} : capacité dynamique, horloge comprise (D-124)
 * @param instantMW    {@code CONSUMER} : consommation à l'instant de la sauvegarde (D-124)
 */
public record SnapshotMachine(String kind, String machineId, String recipeId, String resourceItemId, double clock,
                              Double productivity, Position position, List<Stack> inputs, List<Stack> outputs,
                              Double capacityMW, Double instantMW) {

    /** La même machine avec une autre productivité (bruit de mesure ramené à 1, D-116). */
    SnapshotMachine withProductivity(Double productivity) {
        return new SnapshotMachine(kind, machineId, recipeId, resourceItemId, clock, productivity, position, inputs,
                outputs, capacityMW, instantMW);
    }
}
