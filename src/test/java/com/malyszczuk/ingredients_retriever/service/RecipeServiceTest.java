package com.malyszczuk.ingredients_retriever.service;

import com.malyszczuk.ingredients_retriever.auth.CurrentUser;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.never;
import static org.junit.jupiter.api.Assertions.assertThrows;
import java.util.Optional;
import java.util.NoSuchElementException;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RecipeServiceTest {

    private static final Long USER_ID = 7L;

    @Mock
    private RecipeRepository recipeRepository;

    @Mock
    private CurrentUser currentUser;

    @Mock
    private ShoppingListService shoppingListService;

    @Mock
    private RecipeUrlScraper recipeUrlScraper;

    @Mock
    private IngredientLineParser ingredientLineParser;

    @Mock
    private RecipeTextExtractor recipeTextExtractor;

    @Mock
    private RecipeFileExtractor recipeFileExtractor;

    private RecipeService recipeService;

    @BeforeEach
    void setUp() {
        lenient().when(currentUser.id()).thenReturn(USER_ID);
        recipeService = new RecipeService(recipeRepository, currentUser, shoppingListService, recipeUrlScraper, ingredientLineParser,
                recipeTextExtractor, recipeFileExtractor, new RecipeScaler(new UnitConverter()));
    }

    @Test
    void addRecipeFromFile_persistsExtractedRecipeAsFileSourced_andMergesIntoShoppingList() {
        byte[] content = {1, 2, 3};
        when(recipeFileExtractor.extract("pancakes.pdf", content)).thenReturn(new ExtractedRecipe("Pancakes",
                List.of(new IngredientRequest("flour", BigDecimal.valueOf(200), "g"))));
        when(recipeRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        Recipe result = recipeService.addRecipeFromFile("pancakes.pdf", content);

        assertEquals("Pancakes", result.getTitle());
        assertEquals(RecipeSource.FILE, result.getSourceType());
        assertEquals("pancakes.pdf", result.getSourceReference());
        assertEquals("flour", result.getIngredients().getFirst().getName());
        verify(shoppingListService).addIngredients(any());
    }

    @Test
    void addRecipeFromText_persistsExtractedRecipeAsTextSourced_andMergesIntoShoppingList() {
        when(recipeTextExtractor.extract("pancakes")).thenReturn(new ExtractedRecipe("Pancakes",
                List.of(new IngredientRequest("flour", BigDecimal.valueOf(200), "g"))));
        when(recipeRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        Recipe result = recipeService.addRecipeFromText("  pancakes ");

        assertEquals("Pancakes", result.getTitle());
        assertEquals(RecipeSource.TEXT, result.getSourceType());
        assertEquals("pancakes", result.getSourceReference());
        assertEquals("flour", result.getIngredients().getFirst().getName());
        verify(shoppingListService).addIngredients(any());
    }

    @Test
    void addRecipe_persistsRecipeWithIngredients_andMergesIntoShoppingList() {
        when(recipeRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        List<IngredientRequest> requests = List.of(
                new IngredientRequest("eggs", BigDecimal.valueOf(2), "pcs"),
                new IngredientRequest("flour", BigDecimal.valueOf(200), "g"));

        Recipe result = recipeService.addRecipe("Pancakes", RecipeSource.MANUAL, null, requests);

        assertEquals("Pancakes", result.getTitle());
        assertEquals(2, result.getIngredients().size());
        assertEquals("eggs", result.getIngredients().getFirst().getName());
        assertSame(result, result.getIngredients().getFirst().getRecipe());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Ingredient>> captor = ArgumentCaptor.forClass(List.class);
        verify(shoppingListService).addIngredients(captor.capture());
        assertEquals(2, captor.getValue().size());
    }

    @Test
    void addRecipeFromUrl_scrapesAndParsesLines_thenPersistsAsUrlSourcedRecipe() {
        String url = "https://example.com/pancakes";
        RawRecipe rawRecipe = new RawRecipe("Pancakes", List.of("2 eggs", "200 g flour"));
        when(recipeUrlScraper.scrape(url)).thenReturn(rawRecipe);
        when(ingredientLineParser.parse("2 eggs")).thenReturn(new ParsedIngredientLine("eggs", BigDecimal.valueOf(2), null));
        when(ingredientLineParser.parse("200 g flour")).thenReturn(new ParsedIngredientLine("flour", BigDecimal.valueOf(200), "g"));
        when(recipeRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        Recipe result = recipeService.addRecipeFromUrl(url);

        assertEquals("Pancakes", result.getTitle());
        assertEquals(RecipeSource.URL, result.getSourceType());
        assertEquals(url, result.getSourceReference());
        assertEquals(2, result.getIngredients().size());
        assertEquals("eggs", result.getIngredients().getFirst().getName());
        assertEquals("flour", result.getIngredients().get(1).getName());
        assertEquals("g", result.getIngredients().get(1).getUnit());
    }

    @Test
    void getRecipe_returnsRecipe_whenPresent() {
        Recipe recipe = Recipe.builder().id(1L).title("Pancakes").sourceType(RecipeSource.MANUAL).build();
        when(recipeRepository.findByIdAndUserId(1L, USER_ID)).thenReturn(Optional.of(recipe));

        assertSame(recipe, recipeService.getRecipe(1L));
    }

    @Test
    void getRecipe_throws_whenMissing() {
        when(recipeRepository.findByIdAndUserId(9L, USER_ID)).thenReturn(Optional.empty());

        assertThrows(NoSuchElementException.class, () -> recipeService.getRecipe(9L));
    }

    @Test
    void deleteRecipe_deletesOnly_byDefault() {
        Recipe recipe = Recipe.builder().id(1L).title("Pancakes").sourceType(RecipeSource.MANUAL).build();
        when(recipeRepository.findByIdAndUserId(1L, USER_ID)).thenReturn(Optional.of(recipe));

        recipeService.deleteRecipe(1L, false);

        verify(recipeRepository).delete(recipe);
        verifyNoInteractions(shoppingListService);
    }

    @Test
    void deleteRecipe_alsoRemovesIngredientsFromShoppingList_whenRequested() {
        Recipe recipe = Recipe.builder().id(1L).title("Pancakes").sourceType(RecipeSource.MANUAL).build();
        recipe.addIngredient(Ingredient.builder().name("flour").quantity(BigDecimal.valueOf(200)).unit("g").build());
        when(recipeRepository.findByIdAndUserId(1L, USER_ID)).thenReturn(Optional.of(recipe));

        recipeService.deleteRecipe(1L, true);

        verify(shoppingListService).removeIngredients(recipe.getIngredients());
        verify(recipeRepository).delete(recipe);
    }

    @Test
    void deleteRecipe_throwsAndDeletesNothing_whenMissing() {
        when(recipeRepository.findByIdAndUserId(9L, USER_ID)).thenReturn(Optional.empty());

        assertThrows(NoSuchElementException.class, () -> recipeService.deleteRecipe(9L, true));
        verify(recipeRepository, never()).delete(any());
        verifyNoInteractions(shoppingListService);
    }

    // --- servings scaling ---

    private static final List<IngredientRequest> PANCAKES = List.of(
            new IngredientRequest("flour", BigDecimal.valueOf(200), "g"),
            new IngredientRequest("eggs", BigDecimal.valueOf(3), "pcs"),
            new IngredientRequest("salt", null, null));

    @SuppressWarnings("unchecked")
    private List<Ingredient> addedToShoppingList() {
        ArgumentCaptor<List<Ingredient>> captor = ArgumentCaptor.forClass(List.class);
        verify(shoppingListService).addIngredients(captor.capture());
        return captor.getValue();
    }

    private static String describe(List<Ingredient> ingredients) {
        return ingredients.stream()
                .map(i -> i.getName() + "=" + (i.getQuantity() == null ? null : i.getQuantity().stripTrailingZeros().toPlainString()))
                .toList().toString();
    }

    @Test
    void addRecipe_scalesWhatGoesOnTheList_butKeepsTheRecipesOwnAmounts() {
        when(recipeRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        Recipe result = recipeService.addRecipe("Pancakes", RecipeSource.MANUAL, null, PANCAKES, 6, 4);

        assertEquals(4, result.getBaseServings());
        assertEquals(6, result.getServings());
        assertEquals("[flour=200, eggs=3, salt=null]", describe(result.getIngredients()));
        // 4.5 eggs: rounded up, you can't buy half an egg
        assertEquals("[flour=300, eggs=5, salt=null]", describe(addedToShoppingList()));
    }

    @Test
    void addRecipe_withoutServings_isNotScaled() {
        when(recipeRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        Recipe result = recipeService.addRecipe("Pancakes", RecipeSource.MANUAL, null, PANCAKES, null, 4);

        assertEquals(4, result.getBaseServings());
        assertEquals(4, result.getServings(), "cooked for as many as the recipe makes");
        assertEquals("[flour=200, eggs=3, salt=null]", describe(addedToShoppingList()));
    }

    @Test
    void addRecipe_refusesServings_whenItIsUnknownWhatTheRecipeMakes() {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> recipeService.addRecipe("Pancakes", RecipeSource.MANUAL, null, PANCAKES, 6, null));

        assertEquals(RecipeService.UNKNOWN_BASE_SERVINGS, error.getMessage());
        verifyNoInteractions(recipeRepository, shoppingListService);
    }

    @Test
    void servingsOutOfRange_areRefusedBeforeAnythingIsFetched() {
        assertThrows(IllegalArgumentException.class, () -> recipeService.addRecipeFromUrl("https://example.com/r", 0, null));
        assertThrows(IllegalArgumentException.class, () -> recipeService.addRecipeFromText("pancakes", null, -2));
        assertThrows(IllegalArgumentException.class,
                () -> recipeService.addRecipeFromFile("r.pdf", new byte[]{1}, Recipe.MAX_SERVINGS + 1, 4));

        verifyNoInteractions(recipeUrlScraper, recipeTextExtractor, recipeFileExtractor, recipeRepository, shoppingListService);
    }

    @Test
    void addRecipeFromUrl_scalesFromThePagesYield() {
        String url = "https://example.com/pancakes";
        when(recipeUrlScraper.scrape(url)).thenReturn(new RawRecipe("Pancakes", List.of("200 g flour"), 2));
        when(ingredientLineParser.parse("200 g flour")).thenReturn(new ParsedIngredientLine("flour", BigDecimal.valueOf(200), "g"));
        when(recipeRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        Recipe result = recipeService.addRecipeFromUrl(url, 3, null);

        assertEquals(2, result.getBaseServings());
        assertEquals("[flour=300]", describe(addedToShoppingList()));
    }

    @Test
    void addRecipeFromUrl_needsBaseServings_whenThePageHasNoYield() {
        String url = "https://example.com/pancakes";
        when(recipeUrlScraper.scrape(url)).thenReturn(new RawRecipe("Pancakes", List.of("200 g flour")));

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> recipeService.addRecipeFromUrl(url, 3, null));

        assertEquals(RecipeService.UNKNOWN_BASE_SERVINGS, error.getMessage());
        verifyNoInteractions(recipeRepository, shoppingListService);
    }

    @Test
    void addRecipeFromText_baseServingsOverridesWhatTheModelSaid() {
        when(recipeTextExtractor.extract("pancakes")).thenReturn(new ExtractedRecipe("Pancakes",
                List.of(new IngredientRequest("flour", BigDecimal.valueOf(200), "g")), 4));
        when(recipeRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        Recipe result = recipeService.addRecipeFromText("pancakes", 4, 2);

        assertEquals(2, result.getBaseServings());
        assertEquals("[flour=400]", describe(addedToShoppingList()));
    }

    @Test
    void addRecipeFromFile_keepsTheDocumentsServings_whenNoneAreAskedFor() {
        when(recipeFileExtractor.extract("r.pdf", new byte[]{1})).thenReturn(new ExtractedRecipe("Pancakes",
                List.of(new IngredientRequest("flour", BigDecimal.valueOf(200), "g")), 4));
        when(recipeRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        Recipe result = recipeService.addRecipeFromFile("r.pdf", new byte[]{1}, null, null);

        assertEquals(4, result.getBaseServings());
        assertEquals(4, result.getServings());
    }

    private Recipe savedPancakes(Integer baseServings, Integer servings) {
        Recipe recipe = Recipe.builder().id(1L).userId(USER_ID).title("Pancakes").sourceType(RecipeSource.MANUAL)
                .baseServings(baseServings).servings(servings).build();
        recipe.addIngredient(Ingredient.builder().name("flour").quantity(BigDecimal.valueOf(200)).unit("g").build());
        recipe.addIngredient(Ingredient.builder().name("eggs").quantity(BigDecimal.valueOf(3)).unit("pcs").build());
        when(recipeRepository.findByIdAndUserId(1L, USER_ID)).thenReturn(Optional.of(recipe));
        return recipe;
    }

    @Test
    @SuppressWarnings("unchecked")
    void deleteRecipe_takesOffExactlyTheScaledAmountsItAdded() {
        savedPancakes(4, 6);

        recipeService.deleteRecipe(1L, true);

        ArgumentCaptor<List<Ingredient>> captor = ArgumentCaptor.forClass(List.class);
        verify(shoppingListService).removeIngredients(captor.capture());
        assertEquals("[flour=300, eggs=5]", describe(captor.getValue()));
    }

    @Test
    @SuppressWarnings("unchecked")
    void changeServings_takesTheOldAmountsOff_andPutsTheNewOnesOn() {
        Recipe recipe = savedPancakes(4, 6);
        when(recipeRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        Recipe result = recipeService.changeServings(1L, 2, null);

        ArgumentCaptor<List<Ingredient>> removed = ArgumentCaptor.forClass(List.class);
        verify(shoppingListService).removeIngredients(removed.capture());
        assertEquals("[flour=300, eggs=5]", describe(removed.getValue()));
        // 1.5 eggs: rounded up
        assertEquals("[flour=100, eggs=2]", describe(addedToShoppingList()));
        assertSame(recipe, result);
        assertEquals(2, result.getServings());
        assertEquals(4, result.getBaseServings());
        assertEquals("[flour=200, eggs=3]", describe(result.getIngredients()), "the recipe's own amounts never change");
    }

    @Test
    void changeServings_needsBaseServings_forARecipeThatDoesNotSayWhatItMakes() {
        savedPancakes(null, null);

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> recipeService.changeServings(1L, 8, null));

        assertEquals(RecipeService.UNKNOWN_BASE_SERVINGS, error.getMessage());
        verifyNoInteractions(shoppingListService);
    }

    @Test
    @SuppressWarnings("unchecked")
    void changeServings_withBaseServings_scalesAnUnscaledRecipe() {
        savedPancakes(null, null);
        when(recipeRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        Recipe result = recipeService.changeServings(1L, 8, 4);

        ArgumentCaptor<List<Ingredient>> removed = ArgumentCaptor.forClass(List.class);
        verify(shoppingListService).removeIngredients(removed.capture());
        assertEquals("[flour=200, eggs=3]", describe(removed.getValue()), "it was on the list unscaled");
        assertEquals("[flour=400, eggs=6]", describe(addedToShoppingList()));
        assertEquals(4, result.getBaseServings());
        assertEquals(8, result.getServings());
    }

    @Test
    void changeServings_ofSomeoneElsesRecipe_looksLikeAMissingOne() {
        when(recipeRepository.findByIdAndUserId(9L, USER_ID)).thenReturn(Optional.empty());

        assertThrows(NoSuchElementException.class, () -> recipeService.changeServings(9L, 2, null));
        verifyNoInteractions(shoppingListService);
    }

    @Test
    void changeServings_needsServings() {
        assertThrows(IllegalArgumentException.class, () -> recipeService.changeServings(1L, null, 4));
        verifyNoInteractions(recipeRepository, shoppingListService);
    }
}
