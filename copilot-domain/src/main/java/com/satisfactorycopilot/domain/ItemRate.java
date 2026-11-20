package com.satisfactorycopilot.domain;

import java.util.Objects;

/** Débit par minute d'un item donné. */
public record ItemRate(ItemId item, Rate rate) {

    public ItemRate {
        Objects.requireNonNull(item, "item");
        Objects.requireNonNull(rate, "rate");
    }
}
