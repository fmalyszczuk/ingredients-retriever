package com.malyszczuk.ingredients_retriever.extraction.url;

import java.util.List;

/** @param servings how many servings the page says the recipe makes (its recipeYield), or null if it doesn't say */
public record RawRecipe(String title, List<String> ingredientLines, Integer servings) {

    public RawRecipe(String title, List<String> ingredientLines) {
        this(title, ingredientLines, null);
    }
}
