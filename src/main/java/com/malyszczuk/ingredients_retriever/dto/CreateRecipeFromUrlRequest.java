package com.malyszczuk.ingredients_retriever.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.hibernate.validator.constraints.URL;

/**
 * @param servings     how many servings to cook for (optional)
 * @param baseServings how many servings the recipe makes; only needed when the page doesn't say (optional)
 */
public record CreateRecipeFromUrlRequest(@NotBlank @Size(max = 2048) @URL String url, Integer servings, Integer baseServings) {

    public CreateRecipeFromUrlRequest(String url) {
        this(url, null, null);
    }
}
