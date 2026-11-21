package com.satisfactorycopilot.domain;

/** Identifiant stable d'un schematic (déblocage), indépendant de la langue (ex. "Schematic_1-1_C"). */
public record SchematicId(String value) {

    public SchematicId {
        Ids.requireValid(value, "SchematicId");
    }

    public static SchematicId of(String value) {
        return new SchematicId(value);
    }

    @Override
    public String toString() {
        return value;
    }
}
