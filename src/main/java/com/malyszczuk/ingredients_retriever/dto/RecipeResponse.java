package com.malyszczuk.ingredients_retriever.dto;

import java.time.Instant;
import java.util.List;

/**
 * @param baseServings how many servings the ingredient amounts make, or null if unknown
 * @param servings     how many servings the shopping list was filled for, or null if unknown
 */
public record RecipeResponse(
        Long id,
        String title,
        String sourceType,
        String sourceReference,
        Instant createdAt,
        Integer baseServings,
        Integer servings,
        List<IngredientResponse> ingredients
) {
}
