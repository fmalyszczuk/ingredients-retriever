package com.malyszczuk.ingredients_retriever.service;

import com.malyszczuk.ingredients_retriever.domain.Ingredient;
import com.malyszczuk.ingredients_retriever.domain.Recipe;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.List;

/**
 * What a recipe puts on the shopping list: its ingredients scaled from the servings the recipe makes to the servings the
 * user cooks for. Adding a recipe and taking it off the list again both go through here, so they always use exactly
 * the same amounts.
 */
@Component
@RequiredArgsConstructor
public class RecipeScaler {

    /** The database keeps quantities as NUMERIC(12, 3). */
    private static final int SCALE = 3;

    private final UnitConverter unitConverter;

    /**
     * The ingredients as they go on the shopping list. Unscaled recipes (servings unknown, or the same as the recipe
     * makes) return the recipe's own ingredients; otherwise new, unsaved ingredients with scaled quantities.
     */
    public List<Ingredient> forShoppingList(Recipe recipe) {
        BigDecimal factor = factor(recipe);
        if (factor == null) {
            return recipe.getIngredients();
        }
        return recipe.getIngredients().stream()
                .map(ingredient -> Ingredient.builder()
                        .name(ingredient.getName())
                        .quantity(scale(ingredient.getQuantity(), ingredient.getUnit(), factor))
                        .unit(ingredient.getUnit())
                        .build())
                .toList();
    }

    /** One ingredient's amount as it goes on the shopping list. */
    public BigDecimal shoppingQuantity(Recipe recipe, Ingredient ingredient) {
        BigDecimal factor = factor(recipe);
        return factor == null ? ingredient.getQuantity() : scale(ingredient.getQuantity(), ingredient.getUnit(), factor);
    }

    /** servings / baseServings, or null when there is nothing to scale. */
    private BigDecimal factor(Recipe recipe) {
        Integer base = recipe.getBaseServings();
        Integer servings = recipe.getServings();
        if (base == null || servings == null || base.equals(servings)) {
            return null;
        }
        return BigDecimal.valueOf(servings).divide(BigDecimal.valueOf(base), MathContext.DECIMAL64);
    }

    /**
     * Weights and volumes keep three decimals. Anything that can't be converted (pcs, cans, cloves, no unit) is a count
     * and is rounded up to a whole number: 1.5 eggs means buying 2, and a quarter of an onion still means buying one.
     */
    private BigDecimal scale(BigDecimal quantity, String unit, BigDecimal factor) {
        if (quantity == null) {
            return null;
        }
        BigDecimal scaled = quantity.multiply(factor, MathContext.DECIMAL64);
        return unitConverter.typeOf(unit) == null
                ? scaled.setScale(0, RoundingMode.CEILING)
                : scaled.setScale(SCALE, RoundingMode.HALF_UP);
    }
}
