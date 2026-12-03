package com.malyszczuk.ingredients_retriever.service;

import com.malyszczuk.ingredients_retriever.domain.Ingredient;
import com.malyszczuk.ingredients_retriever.domain.Recipe;
import com.malyszczuk.ingredients_retriever.domain.RecipeSource;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class RecipeScalerTest {

    private final RecipeScaler scaler = new RecipeScaler(new UnitConverter());

    private Recipe recipe(Integer baseServings, Integer servings, Ingredient... ingredients) {
        Recipe recipe = Recipe.builder().title("x").sourceType(RecipeSource.MANUAL)
                .baseServings(baseServings).servings(servings).build();
        for (Ingredient ingredient : ingredients) {
            recipe.addIngredient(ingredient);
        }
        return recipe;
    }

    private static Ingredient ingredient(String name, String quantity, String unit) {
        return Ingredient.builder().name(name).quantity(quantity == null ? null : new BigDecimal(quantity)).unit(unit).build();
    }

    private BigDecimal scaled(Integer baseServings, Integer servings, String quantity, String unit) {
        Recipe recipe = recipe(baseServings, servings, ingredient("x", quantity, unit));
        return scaler.forShoppingList(recipe).getFirst().getQuantity();
    }

    @Test
    void unscaledRecipes_giveTheirOwnIngredients() {
        for (Recipe recipe : List.of(recipe(null, null), recipe(4, null), recipe(4, 4))) {
            assertSame(recipe.getIngredients(), scaler.forShoppingList(recipe));
        }
    }

    @Test
    void weightsAndVolumes_keepThreeDecimals() {
        assertEquals(new BigDecimal("300.000"), scaled(4, 6, "200", "g"));
        assertEquals(new BigDecimal("66.667"), scaled(3, 1, "200", "g"));
        assertEquals(new BigDecimal("0.333"), scaled(3, 1, "1", "tbsp"));
        assertEquals(new BigDecimal("2.500"), scaled(2, 5, "1", "kg"));
    }

    @Test
    void counts_areRoundedUpToAWholeNumber() {
        assertEquals(new BigDecimal("5"), scaled(4, 6, "3", "pcs"));
        assertEquals(new BigDecimal("1"), scaled(4, 1, "1", "pcs"), "a quarter of an onion is still one onion");
        assertEquals(new BigDecimal("2"), scaled(4, 2, "3", null), "no unit counts as a count");
        assertEquals(new BigDecimal("2"), scaled(2, 3, "1", "can"));
        assertEquals(new BigDecimal("6"), scaled(2, 4, "3", "pcs"));
    }

    @Test
    void anUnknownQuantity_staysUnknown() {
        assertNull(scaled(2, 4, null, "g"));
    }

    @Test
    void scaledIngredients_areNewCopies_andTheRecipeIsLeftAlone() {
        Ingredient flour = ingredient("flour", "200", "g");
        Recipe recipe = recipe(4, 8, flour);

        Ingredient onTheList = scaler.forShoppingList(recipe).getFirst();

        assertEquals("flour", onTheList.getName());
        assertEquals("g", onTheList.getUnit());
        assertNull(onTheList.getRecipe());
        assertEquals(new BigDecimal("200"), flour.getQuantity());
    }

    @Test
    void shoppingQuantity_matchesWhatGoesOnTheList() {
        Ingredient eggs = ingredient("eggs", "3", "pcs");
        Recipe recipe = recipe(4, 6, eggs);

        assertEquals(scaler.forShoppingList(recipe).getFirst().getQuantity(), scaler.shoppingQuantity(recipe, eggs));
        assertEquals(new BigDecimal("3"), scaler.shoppingQuantity(recipe(4, 4, eggs), eggs));
    }
}
