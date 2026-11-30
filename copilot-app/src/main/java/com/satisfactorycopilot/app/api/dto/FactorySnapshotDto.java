package com.satisfactorycopilot.app.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * Corps de {@code POST /api/factory-reports} (D-114, D-121) : le relevé d'usine lu dans la sauvegarde par le client.
 * Copie fidèle de {@code FactorySnapshot} : aucune valeur par défaut, un champ absent reste {@code null} pour que la
 * validation du cas d'usage le refuse, champ par champ.
 *
 * @param schematicIds schematics achetés
 * @param machines     machines de l'usine
 */
@Schema(description = "Relevé d'usine lu dans la sauvegarde. Une propriété inconnue est rejetée (400)")
public record FactorySnapshotDto(
        @Schema(description = "Schematics achetés lus dans la sauvegarde ; un id inconnu du catalogue est ignoré et"
                + " compté, jamais refusé", requiredMode = Schema.RequiredMode.REQUIRED)
        List<String> schematicIds,
        @Schema(description = "Machines de l'usine, au plus 50 000", requiredMode = Schema.RequiredMode.REQUIRED)
        List<MachineDto> machines) {

    /**
     * Une machine du relevé.
     *
     * @param kind           famille de la machine
     * @param machineId      classe de la machine
     * @param recipeId       recette, pour PRODUCTION
     * @param resourceItemId item extrait, pour EXTRACTION
     * @param clock          horloge
     * @param productivity   productivité mesurée
     * @param position       position dans la carte
     * @param inputs         emplacements d'entrée
     * @param outputs        emplacements de sortie
     * @param capacityMW     capacité d'un générateur
     * @param instantMW      consommation instantanée d'un consommateur
     */
    @Schema(name = "SnapshotMachineDto", description = "Une machine du relevé d'usine")
    public record MachineDto(
            @Schema(description = "Famille : PRODUCTION (machine à recette), EXTRACTION (foreuse, pompe à eau, puits),"
                    + " GENERATION (générateur) ou CONSUMER (consommateur sans recette, comme la pompe de pipeline)",
                    allowableValues = {"PRODUCTION", "EXTRACTION", "GENERATION", "CONSUMER"},
                    requiredMode = Schema.RequiredMode.REQUIRED)
            String kind,
            @Schema(description = "Classe de la machine, par exemple Build_ConstructorMk1_C ; un id inconnu du catalogue"
                    + " est ignoré et compté", example = "Build_ConstructorMk1_C",
                    requiredMode = Schema.RequiredMode.REQUIRED)
            String machineId,
            @Schema(description = "Recette, pour PRODUCTION seulement ; absent = machine construite sans recette")
            String recipeId,
            @Schema(description = "Item extrait, pour EXTRACTION seulement ; peut être absent")
            String resourceItemId,
            @Schema(description = "Horloge, 1 = 100 % ; dans ]0 ; 2,5]", requiredMode = Schema.RequiredMode.REQUIRED)
            Double clock,
            @Schema(description = "Productivité mesurée par le jeu sur 300 s, dans [0 ; 1,05] (au-delà de 1, ramenée à 1) ;"
                    + " absent = non mesurée, la machine reste hors bilan")
            Double productivity,
            @Schema(description = "Position dans la carte, pour retrouver la machine dans le jeu",
                    requiredMode = Schema.RequiredMode.REQUIRED)
            PositionDto position,
            @Schema(description = "Contenu des emplacements d'entrée", requiredMode = Schema.RequiredMode.REQUIRED)
            List<StackDto> inputs,
            @Schema(description = "Contenu des emplacements de sortie", requiredMode = Schema.RequiredMode.REQUIRED)
            List<StackDto> outputs,
            @Schema(description = "GENERATION : capacité dynamique, horloge comprise, en MW (≥ 0)")
            Double capacityMW,
            @Schema(description = "CONSUMER : consommation à l'instant de la sauvegarde, en MW (≥ 0)")
            Double instantMW) {
    }

    /**
     * Position d'une machine.
     *
     * @param x abscisse
     * @param y ordonnée
     * @param z altitude
     */
    @Schema(name = "SnapshotPositionDto", description = "Position d'une machine, en centimètres comme dans la sauvegarde")
    public record PositionDto(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Double x,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Double y,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Double z) {
    }

    /**
     * Contenu d'un emplacement.
     *
     * @param itemId id de l'item
     * @param count  nombre d'items
     */
    @Schema(name = "SnapshotStackDto", description = "Contenu d'un emplacement d'inventaire de machine")
    public record StackDto(
            @Schema(description = "Id de l'item, par exemple Desc_IronPlate_C", requiredMode = Schema.RequiredMode.REQUIRED)
            String itemId,
            @Schema(description = "Nombre d'items dans l'emplacement, ≥ 0", requiredMode = Schema.RequiredMode.REQUIRED)
            Double count) {
    }
}
