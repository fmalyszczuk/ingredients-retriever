package com.malyszczuk.ingredients_retriever.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;

import java.util.List;

/**
 * @param baseServings how many servings the given amounts make (optional)
 * @param servings     how many servings to cook for (optional; needs baseServings)
 */
public record CreateRecipeRequest(
        @NotBlank String title,
        String sourceReference,
        @NotEmpty List<@Valid IngredientRequest> ingredients,
        Integer baseServings,
        Integer servings
) {

    public CreateRecipeRequest(String title, String sourceReference, List<IngredientRequest> ingredients) {
        this(title, sourceReference, ingredients, null, null);
    }
}
