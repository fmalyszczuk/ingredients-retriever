package com.malyszczuk.ingredients_retriever.dto;

import jakarta.validation.constraints.NotNull;

/**
 * @param servings     how many servings to cook for
 * @param baseServings how many servings the recipe's amounts make; needed when the recipe doesn't say (optional)
 */
public record UpdateRecipeServingsRequest(@NotNull Integer servings, Integer baseServings) {
}
