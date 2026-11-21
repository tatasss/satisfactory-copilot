package com.satisfactorycopilot.domain;

import java.util.Objects;
import java.util.Set;

/**
 * Schematic du jeu : un déblocage (milestone, recherche MAM, alternative…) qui rend disponibles des recettes.
 * La progression du joueur (D-05 à D-07) est un ensemble de schematics débloqués.
 *
 * @param tier            palier ({@code mTechTier}). Il n'a de sens que pour {@link SchematicType#MILESTONE} (0 à 9) :
 *                        71 alternatives et 20 recherches MAM sont au palier 0. Un preset « jusqu'au palier N »
 *                        doit filtrer les milestones, puis suivre les schematics qu'elles accordent (D-07)
 * Les deux ensembles ont un ordre d'itération non déterministe (Set.copyOf) : pour construire un LP ou une fermeture
 * reproductible, partir de {@code catalog.recipes()} / {@code catalog.schematics()}, ordonnés (R-03).
 *
 * @param unlockedRecipes recettes <em>automatisées</em> débloquées ; les recettes manuelles et cosmétiques ne sont pas
 *                        au catalogue
 * @param grantedSchematics schematics que celui-ci accorde ({@code BP_UnlockSchematic_C}) : la plupart des schematics
 *                          « Custom » qui portent des recettes sont accordés ainsi (T3b). Les données réelles du
 *                          2026-11-21 n'ont ni auto-accord ni cycle, mais rien ne les interdit : une fermeture
 *                          transitive (progression, D-07) doit garder un ensemble de schematics déjà visités
 * @param event           lié à un événement saisonnier (FICSMAS) ; la progression décidera de l'exclure (R-04)
 * @param starting        acquis d'office, sans rien débloquer (réel : {@code Schematic_StartingRecipes_C}). C'est
 *                        l'adaptateur qui le pose : le domaine n'infère rien du format du jeu. Jamais un événement
 */
public record Schematic(SchematicId id, String name, SchematicType type, int tier, Set<RecipeId> unlockedRecipes,
                        Set<SchematicId> grantedSchematics, boolean event, boolean starting) {

    public Schematic {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(type, "type");
        if (tier < 0) {
            throw new IllegalArgumentException(id + ": tier must be >= 0, got " + tier);
        }
        unlockedRecipes = Set.copyOf(Objects.requireNonNull(unlockedRecipes, "unlockedRecipes"));
        grantedSchematics = Set.copyOf(Objects.requireNonNull(grantedSchematics, "grantedSchematics"));
        if (starting && event) {
            throw new IllegalArgumentException(id + ": a starting schematic cannot be an event schematic");
        }
    }
}
