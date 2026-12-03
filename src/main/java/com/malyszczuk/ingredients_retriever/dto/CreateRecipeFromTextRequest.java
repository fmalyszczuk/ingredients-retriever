package com.malyszczuk.ingredients_retriever.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** @param servings how many servings to cook for (optional); baseServings overrides what the model suggests */
public record CreateRecipeFromTextRequest(@NotBlank @Size(max = 200) String text, Integer servings, Integer baseServings) {

    public CreateRecipeFromTextRequest(String text) {
        this(text, null, null);
    }
}
