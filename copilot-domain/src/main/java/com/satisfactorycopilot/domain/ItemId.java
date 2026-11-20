package com.satisfactorycopilot.domain;

/** Identifiant stable d'un item, indépendant de la langue (ex. "Desc_Plastic_C"). */
public record ItemId(String value) {

    public ItemId {
        Ids.requireValid(value, "ItemId");
    }

    public static ItemId of(String value) {
        return new ItemId(value);
    }

    @Override
    public String toString() {
        return value;
    }
}
