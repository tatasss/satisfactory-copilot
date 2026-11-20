package com.satisfactorycopilot.domain;

/** Validation commune des identifiants techniques (ex. "Desc_Plastic_C"). */
final class Ids {

    private Ids() {
    }

    static String requireValid(String value, String kind) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(kind + " must not be blank");
        }
        return value;
    }
}
