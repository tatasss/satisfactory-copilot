package com.satisfactorycopilot.domain;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Progression du joueur : les schematics qu'il a débloqués (D-05). Elle est saisie à la main en v1 (D-07) ; la
 * sauvegarde la remplira plus tard (D-06). Les schematics accordés et ceux de démarrage s'en déduisent via
 * {@link GameCatalog#closure(Progression)}.
 */
public record Progression(Set<SchematicId> unlocked) {

    public Progression {
        unlocked = Set.copyOf(Objects.requireNonNull(unlocked, "unlocked"));
    }

    public static Progression of(SchematicId... unlocked) {
        return new Progression(new HashSet<>(Arrays.asList(unlocked))); // doublons tolérés, Set.of les refuserait
    }

    /**
     * Preset « jusqu'au palier N » : les milestones de palier ≤ n et les tutoriels. Les schematics d'événement
     * (FICSMAS) n'y sont jamais : ils s'ajoutent explicitement (R-04). Disques durs et MAM s'ajoutent aussi par choix.
     */
    public static Progression upToTier(GameCatalog catalog, int n) {
        if (n < 0) {
            throw new IllegalArgumentException("tier must be >= 0, got " + n);
        }
        return new Progression(catalog.schematics().stream()
                .filter(s -> !s.event())
                .filter(s -> s.type() == SchematicType.TUTORIAL
                        || (s.type() == SchematicType.MILESTONE && s.tier() <= n))
                .map(Schematic::id)
                .collect(Collectors.toSet()));
    }
}
