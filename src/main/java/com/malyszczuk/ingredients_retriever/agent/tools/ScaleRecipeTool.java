package com.malyszczuk.ingredients_retriever.agent.tools;

import com.malyszczuk.ingredients_retriever.domain.Recipe;
import com.malyszczuk.ingredients_retriever.service.RecipeScaler;
import com.malyszczuk.ingredients_retriever.service.RecipeService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** "Make the lasagne for 8": cooks a saved recipe for a different number of servings. */
@Component
@RequiredArgsConstructor
public class ScaleRecipeTool implements AgentTool {

    private final RecipeService recipeService;
    private final RecipeScaler recipeScaler;

    @Override
    public String name() {
        return "scale_recipe";
    }

    @Override
    public String description() {
        return "Changes how many servings a SAVED RECIPE is cooked for, identified by its title (or id). Its amounts on "
                + "the shopping list change to match. Not for single shopping list items: use update_item for those.";
    }

    @Override
    public Map<String, Object> parameterSchema() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "title", Map.of("type", "string",
                                "description", "The recipe's title, or a distinctive part of it, e.g. 'lasagne'"),
                        "id", Map.of("type", "number", "description", "The recipe id, if known (from list_recipes)"),
                        "servings", Map.of("type", "number", "description", "How many servings or people to cook for"),
                        "base_servings", Map.of("type", "number",
                                "description", "How many servings the recipe itself makes. Only if the user said so "
                                        + "or the tool asked for it.")
                ),
                "required", List.of("servings")
        );
    }

    @Override
    public boolean changesShoppingList() {
        return true;
    }

    @Override
    public Object execute(Map<String, Object> arguments) {
        Integer servings = RecipeToolSupport.toServings(arguments.get("servings"), "servings");
        if (servings == null) {
            throw new IllegalArgumentException("Say how many servings to cook for");
        }
        Integer baseServings = RecipeToolSupport.toServings(arguments.get("base_servings"), "base_servings");
        Recipe recipe = RecipeToolSupport.resolve(recipeService, arguments, "scale");

        Recipe scaled = recipeService.changeServings(recipe.getId(), servings, baseServings);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("recipeId", scaled.getId());
        result.put("title", scaled.getTitle());
        result.put("servings", scaled.getServings());
        result.put("recipeMakes", scaled.getBaseServings());
        result.put("ingredientsOnShoppingList", RecipeToolSupport.describeIngredients(recipeScaler.forShoppingList(scaled)));
        return result;
    }
}
