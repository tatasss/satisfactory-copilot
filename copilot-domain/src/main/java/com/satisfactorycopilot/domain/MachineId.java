package com.satisfactorycopilot.domain;

/** Identifiant stable d'une machine de production (ex. "Build_OilRefinery_C"). */
public record MachineId(String value) {

    public MachineId {
        Ids.requireValid(value, "MachineId");
    }

    public static MachineId of(String value) {
        return new MachineId(value);
    }

    @Override
    public String toString() {
        return value;
    }
}
