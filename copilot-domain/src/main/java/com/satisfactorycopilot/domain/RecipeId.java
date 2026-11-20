package com.satisfactorycopilot.domain;

/** Identifiant stable d'une recette (ex. "Recipe_Plastic_C"). */
public record RecipeId(String value) {

    public RecipeId {
        Ids.requireValid(value, "RecipeId");
    }

    public static RecipeId of(String value) {
        return new RecipeId(value);
    }

    @Override
    public String toString() {
        return value;
    }
}
