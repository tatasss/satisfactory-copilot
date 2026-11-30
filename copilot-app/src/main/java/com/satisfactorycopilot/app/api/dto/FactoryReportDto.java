package com.satisfactorycopilot.app.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * Réponse de {@code POST /api/factory-reports} (D-115) : copie fidèle de {@code FactoryReport}. Ids et nombres bruts,
 * Les items sont en ids (le client a leurs noms par le catalogue) ; les machines et les recettes portent aussi
 * leur nom, dans la langue du catalogue.
 *
 * @param balance    bilan par item
 * @param underused  machines sous le seuil, groupées
 * @param extractors extracteurs par machine et ressource
 * @param power      électricité
 * @param unmeasured machines sans productivité mesurée
 * @param progress   progression lue dans les schematics
 * @param ignored    éléments inconnus du catalogue
 */
@Schema(description = "Tableau de bord d'une usine. Débits par minute, puissances en MW, ids du jeu ; noms des machines et des recettes")
public record FactoryReportDto(
        @Schema(description = "Bilan par item au débit réel, les items qui se vident en tête")
        List<ItemBalanceDto> balance,
        @Schema(description = "Machines arrêtées ou sous-utilisées (productivité sous 0,95), groupées, la plus grosse"
                + " perte en tête")
        List<UnderusedGroupDto> underused,
        @Schema(description = "Extracteurs regroupés par machine et ressource")
        List<ExtractorGroupDto> extractors,
        @Schema(description = "Électricité") PowerDto power,
        @Schema(description = "Machines sans productivité mesurée, hors bilan") UnmeasuredDto unmeasured,
        @Schema(description = "Progression lue dans les schematics") ProgressDto progress,
        @Schema(description = "Ce que le catalogue ne connaît pas, ignoré et compté") IgnoredDto ignored) {

    /** Texte commun des champs de nom. */
    static final String NOM = "nom dans la langue du catalogue, null si l'id est inconnu";

    /**
     * Bilan d'un item.
     *
     * @param itemId            item
     * @param producedPerMinute produit
     * @param consumedPerMinute consommé
     * @param netPerMinute      net
     * @param productionUnknown production inconnue
     */
    @Schema(name = "FactoryItemBalanceDto", description = "Bilan d'un item, par minute")
    public record ItemBalanceDto(
            String itemId,
            @Schema(description = "Produit par les machines mesurées, par minute ; ne compte pas les extracteurs"
                    + " hors eau, dont la production n'est pas lue")
            double producedPerMinute,
            @Schema(description = "Consommé par les machines mesurées, par minute") double consumedPerMinute,
            @Schema(description = "Produit moins consommé, par minute : négatif quand l'item se vide")
            double netPerMinute,
            @Schema(description = "Vrai si un extracteur hors eau extrait cet item : sa production n'est pas lue, le net"
                    + " est alors un minorant")
            boolean productionUnknown) {
    }

    /**
     * Groupe de machines sous le seuil.
     *
     * @param recipeId       recette
     * @param recipeName     nom de la recette
     * @param machineId      machine
     * @param machineName    nom de la machine
     * @param resourceItemId ressource extraite
     * @param lostItemId     item chiffré
     * @param lostPerMinute  perte
     * @param count          nombre de machines
     * @param machines       les machines
     */
    @Schema(name = "FactoryUnderusedGroupDto", description = "Groupe de machines sous le seuil : par recette, ou par machine et ressource pour un extracteur")
    public record UnderusedGroupDto(
            @Schema(description = "Recette du groupe ; null pour un extracteur", nullable = true) String recipeId,
            @Schema(description = "Nom de la recette, " + NOM + " ; null pour un extracteur", nullable = true)
            String recipeName,
            @Schema(description = "Machine de la recette, ou l'extracteur") String machineId,
            @Schema(description = "Nom de la machine, " + NOM, nullable = true) String machineName,
            @Schema(description = "Ressource extraite, pour un extracteur seulement ; peut être null", nullable = true)
            String resourceItemId,
            @Schema(description = "Item dont la perte est chiffrée : premier produit de la recette ; null pour un"
                    + " extracteur hors eau", nullable = true)
            String lostItemId,
            @Schema(description = "Somme de (nominal - réel) de cet item, par minute ; null pour un extracteur hors eau"
                    + " (sa production n'est pas lue)", nullable = true)
            Double lostPerMinute,
            @Schema(description = "Nombre de machines du groupe") int count,
            @Schema(description = "Les machines, productivité croissante") List<UnderusedMachineDto> machines) {
    }

    /**
     * Une machine sous le seuil.
     *
     * @param productivity productivité mesurée
     * @param clock        horloge
     * @param position     position
     * @param cause        cause
     * @param causeItemId  item manquant
     */
    @Schema(name = "FactoryUnderusedMachineDto", description = "Une machine sous le seuil")
    public record UnderusedMachineDto(
            @Schema(description = "Productivité mesurée, de 0 à 1") double productivity,
            @Schema(description = "Horloge, 1 = 100 %") double clock,
            @Schema(description = "Position dans la carte, en centimètres")
            FactorySnapshotDto.PositionDto position,
            @Schema(description = "INPUT_MISSING : une entrée a moins que la quantité d'un cycle (item dans causeItemId)."
                    + " OUTPUT_BLOCKED : sinon, la sortie ne part pas. Null pour un extracteur à la sortie vide :"
                    + " aucune cause lisible", nullable = true,
                    allowableValues = {"INPUT_MISSING", "OUTPUT_BLOCKED"})
            String cause,
            @Schema(description = "Item manquant, pour INPUT_MISSING seulement", nullable = true) String causeItemId) {
    }

    /**
     * Extracteurs d'une même machine sur une même ressource.
     *
     * @param machineId      machine
     * @param machineName    nom de la machine
     * @param resourceItemId ressource
     * @param count          nombre
     * @param underusedCount nombre sous le seuil
     */
    @Schema(name = "FactoryExtractorGroupDto", description = "Extracteurs d'une même machine sur une même ressource")
    public record ExtractorGroupDto(
            String machineId,
            @Schema(description = "Nom de l'extracteur, " + NOM, nullable = true) String machineName,
            @Schema(description = "Ressource extraite ; peut être null", nullable = true) String resourceItemId,
            @Schema(description = "Tous les extracteurs du groupe, mesurés ou non") int count,
            @Schema(description = "Ceux dont la productivité mesurée est sous le seuil") int underusedCount) {
    }

    /**
     * Électricité.
     *
     * @param consumedMinMW          consommation, borne basse
     * @param consumedMaxMW          consommation, borne haute
     * @param consumedAverageMW      consommation moyenne
     * @param clockedMinMW           puissance à l'horloge, borne basse
     * @param clockedMaxMW           puissance à l'horloge, borne haute
     * @param unmeasuredClockedMinMW non mesurées, borne basse
     * @param unmeasuredClockedMaxMW non mesurées, borne haute
     * @param producedMW             production
     * @param capacityMW             capacité
     * @param unmeasuredCapacityMW   capacité non mesurée
     * @param balanceMW              écart
     * @param consumption            consommation par machine
     * @param production             production par générateur
     */
    @Schema(name = "FactoryPowerDto", description = "Électricité, en MW. Les machines non mesurées n'entrent ni dans la consommation ni dans la"
            + " production : leur puissance à l'horloge et leur capacité sont comptées à part")
    public record PowerDto(
            @Schema(description = "Consommation des machines mesurées, borne basse : puissance à l'horloge (loi de"
                    + " l'horloge) × productivité, plus les consommateurs à l'instant")
            double consumedMinMW,
            @Schema(description = "Consommation des machines mesurées, borne haute") double consumedMaxMW,
            @Schema(description = "Moyenne des deux bornes") double consumedAverageMW,
            @Schema(description = "Mêmes machines mesurées, puissance à l'horloge sans la productivité, borne basse")
            double clockedMinMW,
            @Schema(description = "Idem, borne haute") double clockedMaxMW,
            @Schema(description = "Puissance à l'horloge des machines et extracteurs non mesurés, borne basse")
            double unmeasuredClockedMinMW,
            @Schema(description = "Idem, borne haute") double unmeasuredClockedMaxMW,
            @Schema(description = "Somme sur les générateurs mesurés de capacité × productivité") double producedMW,
            @Schema(description = "Somme des capacités des générateurs mesurés, productivité non appliquée")
            double capacityMW,
            @Schema(description = "Capacité des générateurs non mesurés") double unmeasuredCapacityMW,
            @Schema(description = "Produit moins consommé moyen : négatif en déficit") double balanceMW,
            @Schema(description = "Consommation par machine, la plus grosse en tête")
            List<ConsumptionDto> consumption,
            @Schema(description = "Production par générateur, la plus grosse en tête")
            List<ProductionDto> production) {
    }

    /**
     * Consommation d'un type de machine.
     *
     * @param machineId   machine
     * @param machineName nom de la machine
     * @param count       nombre
     * @param minMW     borne basse
     * @param maxMW     borne haute
     * @param averageMW moyenne
     */
    @Schema(name = "FactoryConsumptionDto", description = "Consommation des machines mesurées d'un type, en MW")
    public record ConsumptionDto(String machineId,
                                 @Schema(description = "Nom de la machine, " + NOM, nullable = true)
                                 String machineName,
                                 @Schema(description = "Nombre de machines mesurées seulement") int count,
                                 double minMW, double maxMW, double averageMW) {
    }

    /**
     * Production d'un type de générateur.
     *
     * @param machineId  générateur
     * @param machineName nom du générateur
     * @param count      nombre
     * @param producedMW production
     * @param capacityMW capacité
     */
    @Schema(name = "FactoryProductionDto", description = "Production des générateurs mesurés d'un type, en MW")
    public record ProductionDto(String machineId,
                                @Schema(description = "Nom du générateur, " + NOM, nullable = true)
                                String machineName,
                                @Schema(description = "Nombre de générateurs mesurés seulement") int count,
                                @Schema(description = "Capacité × productivité") double producedMW,
                                @Schema(description = "Capacité, productivité non appliquée") double capacityMW) {
    }

    /**
     * Un id et son nombre.
     *
     * @param id    id
     * @param name  nom
     * @param count nombre
     */
    @Schema(name = "FactoryIdCountDto", description = "Un id du jeu et le nombre de machines (ou de schematics) qui s'y rattachent")
    public record IdCountDto(String id,
                           @Schema(description = "Nom de la machine ou de la recette, " + NOM, nullable = true)
                           String name,
                           int count) {
    }

    /**
     * Machines non mesurées.
     *
     * @param recipes  par recette
     * @param machines par machine
     */
    @Schema(name = "FactoryUnmeasuredDto", description = "Machines sans productivité mesurée (durée de mesure absente ou nulle), hors bilan")
    public record UnmeasuredDto(
            @Schema(description = "Machines de production, par recette") List<IdCountDto> recipes,
            @Schema(description = "Extracteurs et générateurs, par machine") List<IdCountDto> machines) {
    }

    /**
     * Progression.
     *
     * @param schematicIds       schematics connus
     * @param highestTier        palier le plus haut
     * @param milestonesBought   jalons achetés
     * @param milestonesTotal    jalons du palier
     * @param mamResearchCount   recherches du MAM
     * @param alternateRecipeIds alternatives achetées
     */
    @Schema(name = "FactoryProgressDto", description = "Progression lue dans les schematics connus du catalogue")
    public record ProgressDto(
            @Schema(description = "Schematics connus, dans l'ordre reçu, à renvoyer tels quels dans schematicIds de"
                    + " POST /api/plans")
            List<String> schematicIds,
            @Schema(description = "Palier le plus haut dont au moins un jalon est acheté ; null si aucun", nullable = true)
            Integer highestTier,
            @Schema(description = "Jalons achetés dans ce palier") int milestonesBought,
            @Schema(description = "Jalons de ce palier au catalogue, événements exclus") int milestonesTotal,
            @Schema(description = "Recherches du MAM achetées") int mamResearchCount,
            @Schema(description = "Recettes des alternatives (disques durs) achetées, à cocher dans alternateRecipeIds,"
                    + " dans l'ordre du catalogue")
            List<String> alternateRecipeIds) {
    }

    /**
     * Éléments ignorés.
     *
     * @param unknownRecipes    recettes inconnues
     * @param unknownMachines   machines inconnues
     * @param unknownSchematics schematics inconnus
     * @param noRecipe          machines sans recette
     */
    @Schema(name = "FactoryIgnoredDto", description = "Éléments que le back ne comprend pas, ignorés et comptés sans faire échouer le calcul")
    public record IgnoredDto(
            @Schema(description = "Recettes absentes du catalogue, par id") List<IdCountDto> unknownRecipes,
            @Schema(description = "Machines absentes du catalogue, par id, tous genres confondus")
            List<IdCountDto> unknownMachines,
            @Schema(description = "Nombre de schematics absents du catalogue") int unknownSchematics,
            @Schema(description = "Machines de production sans recette, par machine") List<IdCountDto> noRecipe) {
    }
}
