package com.satisfactorycopilot.solver;

import com.satisfactorycopilot.domain.ItemId;

import java.util.Objects;

/**
 * Contrainte qui borne λ (D-13) : la relâcher ferait monter λ, d'après son multiplicateur dual.
 * <ul>
 *   <li>{@link Kind#CAP} : plafond d'extraction saturé d'une source libre (plafond explicite ou maximum de la carte) ;</li>
 *   <li>{@link Kind#FORBIDDEN_SURPLUS} : bilan strict d'un item sans surplus permis ; l'autoriser ferait monter λ.</li>
 * </ul>
 * Dans un cas dégénéré (plusieurs contraintes saturées ensemble), le dual n'est pas unique : au moins une des
 * contraintes en cause est nommée, sans garantie que la relâcher seule suffise.
 */
public record Bottleneck(Kind kind, ItemId item) {

    public enum Kind { CAP, FORBIDDEN_SURPLUS }

    public Bottleneck {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(item, "item");
    }
}
