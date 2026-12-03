package com.malyszczuk.ingredients_retriever.agent.tools;

import com.malyszczuk.ingredients_retriever.domain.Ingredient;
import com.malyszczuk.ingredients_retriever.domain.Recipe;
import com.malyszczuk.ingredients_retriever.domain.RecipeSource;
import com.malyszczuk.ingredients_retriever.service.RecipeScaler;
import com.malyszczuk.ingredients_retriever.service.RecipeService;
import com.malyszczuk.ingredients_retriever.service.UnitConverter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ScaleRecipeToolTest {

    @Mock
    private RecipeService recipeService;

    private ScaleRecipeTool tool;

    @BeforeEach
    void setUp() {
        tool = new ScaleRecipeTool(recipeService, new RecipeScaler(new UnitConverter()));
    }

    private Recipe lasagne(Integer baseServings, Integer servings) {
        Recipe recipe = Recipe.builder().id(3L).title("Lasagne").sourceType(RecipeSource.URL)
                .baseServings(baseServings).servings(servings).build();
        recipe.addIngredient(Ingredient.builder().name("beef mince").quantity(BigDecimal.valueOf(500)).unit("g").build());
        recipe.addIngredient(Ingredient.builder().name("onion").quantity(BigDecimal.ONE).unit("pcs").build());
        return recipe;
    }

    @Test
    @SuppressWarnings("unchecked")
    void execute_findsTheRecipeByTitle_andScalesIt() {
        when(recipeService.listRecipes()).thenReturn(List.of(lasagne(4, 4)));
        when(recipeService.changeServings(3L, 6, null)).thenReturn(lasagne(4, 6));

        Map<String, Object> result = (Map<String, Object>) tool.execute(Map.of("title", "lasagne", "servings", 6));

        assertEquals(3L, result.get("recipeId"));
        assertEquals(6, result.get("servings"));
        assertEquals(4, result.get("recipeMakes"));
        // 1.5 onions: you buy 2
        assertEquals(List.of("750 g beef mince", "2 pcs onion"), result.get("ingredientsOnShoppingList"));
    }

    @Test
    void execute_passesBaseServingsOn_forARecipeThatDoesNotSayWhatItMakes() {
        when(recipeService.getRecipe(3L)).thenReturn(lasagne(null, null));
        when(recipeService.changeServings(3L, 8, 4)).thenReturn(lasagne(4, 8));

        tool.execute(Map.of("id", "3", "servings", "8", "base_servings", 4));

        verify(recipeService).changeServings(3L, 8, 4);
    }

    @Test
    void execute_needsServings() {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> tool.execute(Map.of("title", "lasagne")));

        assertTrue(error.getMessage().contains("servings"));
        verify(recipeService, never()).changeServings(any(), any(), any());
    }

    @Test
    void execute_reportsAnUnknownRecipe() {
        when(recipeService.listRecipes()).thenReturn(List.of(lasagne(4, 4)));

        assertThrows(NoSuchElementException.class, () -> tool.execute(Map.of("title", "curry", "servings", 2)));
        verify(recipeService, never()).changeServings(any(), any(), any());
    }

    @Test
    void execute_asksWhichOne_whenSeveralRecipesMatch() {
        Recipe veggie = Recipe.builder().id(4L).title("Veggie Lasagne").sourceType(RecipeSource.TEXT).build();
        when(recipeService.listRecipes()).thenReturn(List.of(lasagne(4, 4), veggie));

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> tool.execute(Map.of("title", "lasag", "servings", 2)));

        assertTrue(error.getMessage().contains("[3] Lasagne") && error.getMessage().contains("[4] Veggie Lasagne"));
    }
}
