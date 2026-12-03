package com.malyszczuk.ingredients_retriever.agent.tools;

import com.malyszczuk.ingredients_retriever.domain.Ingredient;
import com.malyszczuk.ingredients_retriever.domain.Recipe;
import com.malyszczuk.ingredients_retriever.service.RecipeService;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.stream.Collectors;

/** Compact, model-friendly descriptions of recipes: the model's context window is small. */
final class RecipeToolSupport {

    private static final int MAX_INGREDIENTS_SHOWN = 30;

    private RecipeToolSupport() {
    }

    static List<String> describeIngredients(Recipe recipe) {
        return describeIngredients(recipe.getIngredients());
    }

    static List<String> describeIngredients(List<Ingredient> ingredients) {
        return ingredients.stream()
                .limit(MAX_INGREDIENTS_SHOWN)
                .map(RecipeToolSupport::describe)
                .toList();
    }

    // "200 g flour", "2 eggs", or just "salt" when there is no quantity.
    private static String describe(Ingredient ingredient) {
        StringBuilder text = new StringBuilder();
        if (ingredient.getQuantity() != null) {
            text.append(ingredient.getQuantity().stripTrailingZeros().toPlainString()).append(' ');
        }
        if (ingredient.getUnit() != null && !ingredient.getUnit().isBlank()) {
            text.append(ingredient.getUnit()).append(' ');
        }
        return text.append(ingredient.getName()).toString();
    }

    /** Accepts 3, 3.0 and "3" (the model is not consistent about numbers) but not 3.5 or text. */
    static long toId(Object value) {
        if (value == null) {
            throw new IllegalArgumentException("The recipe id is required");
        }
        try {
            return new BigDecimal(value.toString().trim()).longValueExact();
        } catch (ArithmeticException | NumberFormatException e) {
            throw new IllegalArgumentException("The recipe id must be a whole number, but was '" + value + "'");
        }
    }

    /** A number of servings, accepted like {@link #toId}; null or blank when not given. The range is checked by RecipeService. */
    static Integer toServings(Object value, String parameter) {
        if (value == null || value.toString().isBlank()) {
            return null;
        }
        try {
            return new BigDecimal(value.toString().trim()).intValueExact();
        } catch (ArithmeticException | NumberFormatException e) {
            throw new IllegalArgumentException(parameter + " must be a whole number, but was '" + value + "'");
        }
    }

    /**
     * The saved recipe the model means: by id if it gives one, else by title (an exact match first, then a part of the
     * title). Several matches are an error listing them, so the model asks the user which one.
     *
     * @param purpose what the recipe is wanted for, for the error message, e.g. "delete"
     */
    static Recipe resolve(RecipeService recipeService, Map<String, Object> arguments, String purpose) {
        Object id = arguments.get("id");
        if (id != null && !id.toString().isBlank()) {
            return recipeService.getRecipe(toId(id));
        }

        Object title = arguments.get("title");
        String wanted = title == null ? "" : title.toString().trim().toLowerCase(Locale.ROOT);
        if (wanted.isEmpty()) {
            throw new IllegalArgumentException("Give the title of the recipe to " + purpose);
        }

        List<Recipe> recipes = recipeService.listRecipes();
        List<Recipe> exact = recipes.stream().filter(r -> r.getTitle().toLowerCase(Locale.ROOT).equals(wanted)).toList();
        List<Recipe> candidates = exact.isEmpty()
                ? recipes.stream().filter(r -> r.getTitle().toLowerCase(Locale.ROOT).contains(wanted)).toList()
                : exact;

        if (candidates.isEmpty()) {
            throw new NoSuchElementException("No saved recipe matches '" + title + "'. Use list_recipes to see them.");
        }
        if (candidates.size() > 1) {
            String options = candidates.stream()
                    .map(r -> "[" + r.getId() + "] " + r.getTitle())
                    .collect(Collectors.joining(", "));
            throw new IllegalArgumentException("Several recipes match '" + title + "': " + options
                    + ". Ask the user which one.");
        }
        return candidates.getFirst();
    }
}
