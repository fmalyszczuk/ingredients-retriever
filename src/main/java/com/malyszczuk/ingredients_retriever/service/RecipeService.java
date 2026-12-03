package com.malyszczuk.ingredients_retriever.service;

import com.malyszczuk.ingredients_retriever.auth.CurrentUser;
import com.malyszczuk.ingredients_retriever.domain.Ingredient;
import com.malyszczuk.ingredients_retriever.domain.Recipe;
import com.malyszczuk.ingredients_retriever.domain.RecipeSource;
import com.malyszczuk.ingredients_retriever.dto.IngredientRequest;
import com.malyszczuk.ingredients_retriever.extraction.IngredientLineParser;
import com.malyszczuk.ingredients_retriever.extraction.ParsedIngredientLine;
import com.malyszczuk.ingredients_retriever.extraction.file.RecipeFileExtractor;
import com.malyszczuk.ingredients_retriever.extraction.text.ExtractedRecipe;
import com.malyszczuk.ingredients_retriever.extraction.text.RecipeTextExtractor;
import com.malyszczuk.ingredients_retriever.extraction.url.RawRecipe;
import com.malyszczuk.ingredients_retriever.extraction.url.RecipeUrlScraper;
import com.malyszczuk.ingredients_retriever.repository.RecipeRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.NoSuchElementException;

@Service
@RequiredArgsConstructor
public class RecipeService {

    private final RecipeRepository recipeRepository;
    private final CurrentUser currentUser;
    private final ShoppingListService shoppingListService;
    private final RecipeUrlScraper recipeUrlScraper;
    private final IngredientLineParser ingredientLineParser;
    private final RecipeTextExtractor recipeTextExtractor;
    private final RecipeFileExtractor recipeFileExtractor;
    private final RecipeScaler recipeScaler;

    static final String UNKNOWN_BASE_SERVINGS =
            "This recipe doesn't say how many servings it makes, so it can't be scaled. Give baseServings too "
                    + "(how many servings the recipe's amounts are for).";

    @Transactional(readOnly = true)
    public List<Recipe> listRecipes() {
        return recipeRepository.findAllByUserIdOrderById(currentUser.id());
    }

    @Transactional(readOnly = true)
    public Recipe getRecipe(Long id) {
        return recipeRepository.findByIdAndUserId(id, currentUser.id())
                .orElseThrow(() -> new NoSuchElementException("No recipe with id " + id));
    }

    @Transactional
    public void deleteRecipe(Long id, boolean removeFromShoppingList) {
        Recipe recipe = getRecipe(id);

        if (removeFromShoppingList) {
            // exactly what adding it put there, scaled the same way
            shoppingListService.removeIngredients(recipeScaler.forShoppingList(recipe));
        }
        recipeRepository.delete(recipe);
    }

    /**
     * Cooks the recipe for a different number of servings: takes what it put on the shopping list off again and adds
     * the newly scaled amounts.
     *
     * @param servings     how many servings to cook for (required)
     * @param baseServings how many servings the recipe's amounts make; needed when the recipe doesn't say, and
     *                     otherwise corrects what it said
     * @throws IllegalArgumentException if the servings are out of range, or the recipe makes an unknown number of
     *                                  servings and baseServings is not given (400)
     */
    @Transactional
    public Recipe changeServings(Long id, Integer servings, Integer baseServings) {
        if (servings == null) {
            throw new IllegalArgumentException("servings is required");
        }
        checkServings(servings, baseServings);
        Recipe recipe = getRecipe(id);
        ServingsPlan plan = plan(recipe.getBaseServings(), servings, baseServings);

        shoppingListService.removeIngredients(recipeScaler.forShoppingList(recipe));
        recipe.setBaseServings(plan.base());
        recipe.setServings(plan.servings());
        shoppingListService.addIngredients(recipeScaler.forShoppingList(recipe));

        return recipeRepository.save(recipe);
    }

    @Transactional
    public Recipe addRecipe(String title, RecipeSource sourceType, String sourceReference,
                             List<IngredientRequest> ingredientRequests) {
        return addRecipe(title, sourceType, sourceReference, ingredientRequests, null, null);
    }

    /**
     * @param servings     how many servings to cook for, or null for as many as the recipe makes
     * @param baseServings how many servings the given amounts make, or null if unknown
     */
    @Transactional
    public Recipe addRecipe(String title, RecipeSource sourceType, String sourceReference,
                             List<IngredientRequest> ingredientRequests, Integer servings, Integer baseServings) {
        checkServings(servings, baseServings);
        return save(title, sourceType, sourceReference, ingredientRequests, plan(null, servings, baseServings));
    }

    private Recipe save(String title, RecipeSource sourceType, String sourceReference,
                        List<IngredientRequest> ingredientRequests, ServingsPlan plan) {
        Recipe recipe = Recipe.builder()
                .userId(currentUser.id())
                .title(title)
                .sourceType(sourceType)
                .sourceReference(sourceReference)
                .baseServings(plan.base())
                .servings(plan.servings())
                .build();

        ingredientRequests.forEach(request -> recipe.addIngredient(
                Ingredient.builder()
                        .name(request.name())
                        .quantity(request.quantity())
                        .unit(request.unit())
                        .build()));

        Recipe saved = recipeRepository.save(recipe);
        shoppingListService.addIngredients(recipeScaler.forShoppingList(saved));

        return saved;
    }

    @Transactional
    public Recipe addRecipeFromUrl(String url) {
        return addRecipeFromUrl(url, null, null);
    }

    /** Servings as for {@link #addRecipe(String, RecipeSource, String, List, Integer, Integer)}; baseServings overrides the page's yield. */
    @Transactional
    public Recipe addRecipeFromUrl(String url, Integer servings, Integer baseServings) {
        checkServings(servings, baseServings);
        RawRecipe rawRecipe = recipeUrlScraper.scrape(url);
        ServingsPlan plan = plan(rawRecipe.servings(), servings, baseServings);

        List<IngredientRequest> ingredientRequests = rawRecipe.ingredientLines().stream()
                .map(ingredientLineParser::parse)
                .map(this::toIngredientRequest)
                .toList();

        return save(rawRecipe.title(), RecipeSource.URL, url, ingredientRequests, plan);
    }

    @Transactional
    public Recipe addRecipeFromText(String text) {
        return addRecipeFromText(text, null, null);
    }

    @Transactional
    public Recipe addRecipeFromText(String text, Integer servings, Integer baseServings) {
        checkServings(servings, baseServings);
        String trimmedText = text.trim();
        ExtractedRecipe extracted = recipeTextExtractor.extract(trimmedText);

        return save(extracted.title(), RecipeSource.TEXT, trimmedText, extracted.ingredients(),
                plan(extracted.servings(), servings, baseServings));
    }

    @Transactional
    public Recipe addRecipeFromFile(String filename, byte[] content) {
        return addRecipeFromFile(filename, content, null, null);
    }

    @Transactional
    public Recipe addRecipeFromFile(String filename, byte[] content, Integer servings, Integer baseServings) {
        checkServings(servings, baseServings);
        ExtractedRecipe extracted = recipeFileExtractor.extract(filename, content);

        return save(extracted.title(), RecipeSource.FILE, filename, extracted.ingredients(),
                plan(extracted.servings(), servings, baseServings));
    }

    /** The servings a recipe is stored with: what its amounts make, and what the user cooks for. */
    private record ServingsPlan(Integer base, Integer servings) {
    }

    /**
     * @param found        what the source said the recipe makes, or null
     * @param servings     what the user asked to cook for, or null for "as many as the recipe makes"
     * @param baseServings what the user said the recipe makes, overriding {@code found}, or null
     */
    private ServingsPlan plan(Integer found, Integer servings, Integer baseServings) {
        Integer base = baseServings != null ? baseServings : found;
        if (servings == null) {
            return new ServingsPlan(base, base);
        }
        if (base == null) {
            throw new IllegalArgumentException(UNKNOWN_BASE_SERVINGS);
        }
        return new ServingsPlan(base, servings);
    }

    // Checked before any extraction, so a bad request never costs a page fetch or a model call.
    private void checkServings(Integer servings, Integer baseServings) {
        checkServings("servings", servings);
        checkServings("baseServings", baseServings);
    }

    private void checkServings(String field, Integer value) {
        if (value != null && (value < 1 || value > Recipe.MAX_SERVINGS)) {
            throw new IllegalArgumentException(field + " must be between 1 and " + Recipe.MAX_SERVINGS);
        }
    }

    private IngredientRequest toIngredientRequest(ParsedIngredientLine parsed) {
        return new IngredientRequest(parsed.name(), parsed.quantity(), parsed.unit());
    }
}
