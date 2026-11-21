package com.satisfactorycopilot.solver;

/**
 * Sort du surplus d'un item (D-04). Par défaut : {@link #ALLOWED} si l'item est sinkable, {@link #FORBIDDEN} sinon ;
 * une source libre est toujours {@link #FORBIDDEN} (S3-4).
 */
public enum SurplusPolicy {
    /** Le surplus est permis (il part au Sink s'il est sinkable). */
    ALLOWED,
    /** Bilan strict : tout ce qui est produit est consommé ou livré. */
    FORBIDDEN,
    /**
     * Permis, mais minimisé : la somme des surplus pénalisés (pièces et m³ additionnés tels quels) est un niveau ajouté
     * automatiquement en dernier (L-03). C'est donc un départage, pas un coût : un surplus n'est évité que si l'éviter ne
     * coûte rien de plus aux critères précédents (au-delà de leur tolérance de figement).
     */
    PENALIZED
}
