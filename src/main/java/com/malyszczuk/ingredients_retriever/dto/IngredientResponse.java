package com.malyszczuk.ingredients_retriever.dto;

import java.math.BigDecimal;

/**
 * @param quantity         the amount as the recipe gives it
 * @param shoppingQuantity the amount scaled to the servings being cooked for, as it went on the shopping list
 */
public record IngredientResponse(
        Long id,
        String name,
        BigDecimal quantity,
        String unit,
        BigDecimal shoppingQuantity
) {
}
