package com.satisfactorycopilot.app.api.dto;

import com.satisfactorycopilot.domain.Machine;

/** Machine référencée par une recette : identifiant du jeu et nom localisé. */
public record MachineRefDto(String id, String name) {

    public static MachineRefDto of(Machine machine) {
        return new MachineRefDto(machine.id().value(), machine.name());
    }
}
