package com.satisfactorycopilot.application.factory;

import java.util.List;

/**
 * Tableau de bord d'une usine (D-115) : le résultat de {@link FactoryReportUseCase}. Les items sont en ids seuls (le
 * client a leurs noms par le catalogue) ; les machines et les recettes portent aussi leur nom, dans la langue du
 * catalogue, que le client n'a pas pour les machines ni pour les recettes standard : {@code null} quand l'id est
 * inconnu du catalogue. Les débits sont par minute, les puissances en MW.
 *
 * @param balance    bloc 1, bilan par item, les items qui se vident en tête
 * @param underused  bloc 2, machines arrêtées ou sous-utilisées, groupées, la plus grosse perte en tête
 * @param extractors extracteurs regroupés par machine et ressource (D-117)
 * @param power      bloc 3, électricité (D-124)
 * @param unmeasured machines à productivité non mesurée, hors bilan (D-116)
 * @param progress   progression lue dans les schematics (D-122)
 * @param ignored    ce que le catalogue ne connaît pas, compté sans faire échouer le calcul (D-121)
 */
public record FactoryReport(List<ItemBalance> balance, List<UnderusedGroup> underused,
                            List<ExtractorGroup> extractors, Power power, Unmeasured unmeasured, Progress progress,
                            Ignored ignored) {

    /**
     * Bilan d'un item au débit réel (D-116).
     *
     * @param producedPerMinute  produit par les machines mesurées ; ne compte pas les extracteurs de production inconnue
     * @param consumedPerMinute  consommé par les machines mesurées
     * @param netPerMinute       produit moins consommé : négatif quand l'item se vide
     * @param productionUnknown  vrai si un extracteur hors eau extrait cet item : sa production n'est pas lue (D-117),
     *                           le net est alors un minorant
     */
    public record ItemBalance(String itemId, double producedPerMinute, double consumedPerMinute, double netPerMinute,
                              boolean productionUnknown) {
    }

    /** Cause d'une sous-utilisation, déduite des inventaires (D-123). */
    public enum Cause {
        /** Une entrée de la recette a moins que sa quantité d'un cycle ; l'item est dans {@link UnderusedMachine#causeItemId}. */
        INPUT_MISSING,
        /** Sinon : la sortie ne part pas. */
        OUTPUT_BLOCKED
    }

    /**
     * Groupe de machines sous le seuil : par recette, ou, pour un extracteur, par machine et ressource.
     *
     * @param recipeId        recette du groupe, {@code null} pour un extracteur
     * @param recipeName      nom de la recette, {@code null} pour un extracteur
     * @param machineId       machine de la recette, ou l'extracteur
     * @param machineName     nom de cette machine
     * @param resourceItemId  ressource extraite, pour un extracteur seulement (peut être {@code null})
     * @param lostItemId      item dont la perte est chiffrée : premier produit de la recette (D-20) ; {@code null} pour
     *                        un extracteur hors eau
     * @param lostPerMinute   somme de (nominal - réel) de cet item ; {@code null} pour un extracteur hors eau (D-117)
     * @param count           nombre de machines du groupe
     * @param machines        les machines, productivité croissante
     */
    public record UnderusedGroup(String recipeId, String recipeName, String machineId, String machineName,
                                 String resourceItemId, String lostItemId, Double lostPerMinute, int count,
                                 List<UnderusedMachine> machines) {
    }

    /**
     * Une machine sous le seuil.
     *
     * @param causeItemId item manquant, seulement pour {@link Cause#INPUT_MISSING}
     * @param cause       {@code null} pour un extracteur dont la sortie est vide : aucune cause lisible
     */
    public record UnderusedMachine(double productivity, double clock, Position position, Cause cause,
                                   String causeItemId) {
    }

    /**
     * Extracteurs d'une même machine sur une même ressource (D-117).
     *
     * @param machineName    nom de l'extracteur
     * @param count          tous les extracteurs du groupe, mesurés ou non
     * @param underusedCount ceux dont la productivité mesurée est sous le seuil
     */
    public record ExtractorGroup(String machineId, String machineName, String resourceItemId, int count,
                                 int underusedCount) {
    }

    /**
     * Électricité (D-10, D-116, D-124). Les machines non mesurées n'entrent ni dans la consommation ni dans la
     * production : leur puissance à l'horloge et leur capacité sont comptées à part.
     *
     * @param consumedMinMW          consommation des machines mesurées, borne basse : puissance à l'horloge (loi de
     *                               l'horloge sur chaque borne) × productivité, plus les consommateurs à l'instant
     * @param consumedMaxMW          borne haute de la consommation
     * @param consumedAverageMW      moyenne des deux bornes (D-10)
     * @param clockedMinMW           les mêmes machines mesurées, puissance à l'horloge sans la productivité, borne
     *                               basse. Elle comprend la consommation instantanée des consommateurs (pompes), qui n'a
     *                               pas de productivité : comptée telle quelle ici comme dans la consommation, ce n'est
     *                               donc pas une puissance « à pleine productivité » des seules machines de production
     * @param clockedMaxMW           idem, borne haute (même remarque sur les consommateurs)
     * @param unmeasuredClockedMinMW puissance à l'horloge des machines de production et extracteurs non mesurés, borne basse
     * @param unmeasuredClockedMaxMW idem, borne haute
     * @param producedMW             somme sur les générateurs mesurés de capacité × productivité
     * @param capacityMW             somme des capacités des générateurs mesurés, productivité non appliquée
     * @param unmeasuredCapacityMW   capacité des générateurs non mesurés
     * @param balanceMW              produit moins consommé moyen
     * @param consumption            répartition de la consommation par machine, la plus grosse en tête
     * @param production             répartition de la production par générateur, la plus grosse en tête
     */
    public record Power(double consumedMinMW, double consumedMaxMW, double consumedAverageMW, double clockedMinMW,
                        double clockedMaxMW, double unmeasuredClockedMinMW, double unmeasuredClockedMaxMW,
                        double producedMW, double capacityMW, double unmeasuredCapacityMW, double balanceMW,
                        List<Consumption> consumption, List<Production> production) {
    }

    /**
     * Consommation des machines mesurées d'un type ; le nombre ne compte que les machines mesurées.
     *
     * @param machineName nom de la machine, {@code null} si elle est inconnue du catalogue
     */
    public record Consumption(String machineId, String machineName, int count, double minMW, double maxMW,
                              double averageMW) {
    }

    /**
     * Production des générateurs mesurés d'un type ; le nombre ne compte que les générateurs mesurés.
     *
     * @param machineName nom du générateur, {@code null} s'il est inconnu du catalogue (réel : le brûleur du HUB)
     */
    public record Production(String machineId, String machineName, int count, double producedMW, double capacityMW) {
    }

    /**
     * Un id de machine ou de recette et le nombre de machines qui s'y rattachent.
     *
     * @param name nom de la recette ou de la machine, {@code null} pour un id inconnu du catalogue
     */
    public record IdCount(String id, String name, int count) {
    }

    /**
     * Machines sans productivité mesurée (durée de mesure absente ou nulle, D-116).
     *
     * @param recipes  machines de production, par recette
     * @param machines extracteurs et générateurs, par machine
     */
    public record Unmeasured(List<IdCount> recipes, List<IdCount> machines) {
    }

    /**
     * Progression lue dans les schematics connus du catalogue (D-122).
     *
     * @param schematicIds       les schematics connus, dans l'ordre reçu, à renvoyer tels quels à POST /api/plans
     * @param highestTier        palier le plus haut dont au moins un jalon est acheté ; null si aucun
     * @param milestonesBought   jalons achetés dans ce palier
     * @param milestonesTotal    jalons de ce palier au catalogue, événements exclus
     * @param mamResearchCount   recherches du MAM achetées
     * @param alternateRecipeIds recettes des alternatives (disques durs) achetées, à cocher, dans l'ordre du catalogue
     */
    public record Progress(List<String> schematicIds, Integer highestTier, int milestonesBought, int milestonesTotal,
                           int mamResearchCount, List<String> alternateRecipeIds) {
    }

    /**
     * Éléments que le back ne comprend pas, ignorés et comptés (D-121).
     *
     * @param unknownRecipes    recettes absentes du catalogue, par id
     * @param unknownMachines   machines absentes du catalogue, par id, tous genres confondus
     * @param unknownSchematics schematics absents du catalogue
     * @param noRecipe          machines de production sans recette, par machine
     */
    public record Ignored(List<IdCount> unknownRecipes, List<IdCount> unknownMachines, int unknownSchematics,
                          List<IdCount> noRecipe) {
    }
}
