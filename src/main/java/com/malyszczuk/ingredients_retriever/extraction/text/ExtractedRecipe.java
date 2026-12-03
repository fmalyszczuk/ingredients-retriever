package com.malyszczuk.ingredients_retriever.extraction.text;

import com.malyszczuk.ingredients_retriever.dto.IngredientRequest;

import java.util.List;

/** @param servings how many servings the ingredient amounts make, or null if unknown */
public record ExtractedRecipe(String title, List<IngredientRequest> ingredients, Integer servings) {

    public ExtractedRecipe(String title, List<IngredientRequest> ingredients) {
        this(title, ingredients, null);
    }
}
