package com.malyszczuk.ingredients_retriever.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.doThrow;
import java.util.NoSuchElementException;
import com.malyszczuk.ingredients_retriever.domain.Ingredient;
import com.malyszczuk.ingredients_retriever.domain.Recipe;
import com.malyszczuk.ingredients_retriever.domain.RecipeSource;
import com.malyszczuk.ingredients_retriever.dto.CreateRecipeRequest;
import com.malyszczuk.ingredients_retriever.dto.IngredientRequest;
import com.malyszczuk.ingredients_retriever.extraction.RecipeExtractionException;
import com.malyszczuk.ingredients_retriever.net.UnsafeUrlException;
import com.malyszczuk.ingredients_retriever.extraction.file.UnsupportedFileTypeException;
import com.malyszczuk.ingredients_retriever.service.RecipeScaler;
import com.malyszczuk.ingredients_retriever.service.RecipeService;
import com.malyszczuk.ingredients_retriever.service.UnitConverter;
import org.springframework.context.annotation.Import;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.client.ResourceAccessException;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Controller logic only: authentication is covered by SecurityIntegrationTest, which runs the real filter chain.
@WebMvcTest(RecipeController.class)
@Import({RecipeScaler.class, UnitConverter.class})
@AutoConfigureMockMvc(addFilters = false)
class RecipeControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private RecipeService recipeService;

    @Test
    void addRecipe_returnsCreatedRecipeWithIngredients() throws Exception {
        Recipe recipe = Recipe.builder()
                .id(1L)
                .title("Pancakes")
                .sourceType(RecipeSource.MANUAL)
                .build();
        Ingredient ingredient = Ingredient.builder()
                .id(1L)
                .name("eggs")
                .quantity(BigDecimal.valueOf(2))
                .unit("pcs")
                .recipe(recipe)
                .build();
        recipe.setIngredients(List.of(ingredient));

        CreateRecipeRequest request = new CreateRecipeRequest("Pancakes", null,
                List.of(new IngredientRequest("eggs", BigDecimal.valueOf(2), "pcs")));

        when(recipeService.addRecipe(eq("Pancakes"), eq(RecipeSource.MANUAL), isNull(), any(), isNull(), isNull()))
                .thenReturn(recipe);

        mockMvc.perform(post("/recipes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value("Pancakes"))
                .andExpect(jsonPath("$.ingredients[0].name").value("eggs"));
    }

    @Test
    void addRecipe_rejectsEmptyIngredientList() throws Exception {
        CreateRecipeRequest request = new CreateRecipeRequest("Pancakes", null, List.of());

        mockMvc.perform(post("/recipes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void addRecipeFromText_returnsCreatedRecipe() throws Exception {
        Recipe recipe = Recipe.builder().id(1L).title("Pancakes").sourceType(RecipeSource.TEXT).build();
        recipe.setIngredients(List.of(Ingredient.builder().id(1L).name("flour").recipe(recipe).build()));
        when(recipeService.addRecipeFromText("pancakes", null, null)).thenReturn(recipe);

        mockMvc.perform(post("/recipes/from-text")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\": \"pancakes\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sourceType").value("TEXT"))
                .andExpect(jsonPath("$.ingredients[0].name").value("flour"));
    }

    @Test
    void addRecipeFromText_rejectsBlankText() throws Exception {
        mockMvc.perform(post("/recipes/from-text")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\": \"  \"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void addRecipeFromText_returnsUnprocessable_whenExtractionFails() throws Exception {
        when(recipeService.addRecipeFromText("asdf", null, null)).thenThrow(new RecipeExtractionException("no ingredients"));

        mockMvc.perform(post("/recipes/from-text")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\": \"asdf\"}"))
                .andExpect(status().isUnprocessableContent());
    }

    @Test
    void addRecipeFromText_returnsServiceUnavailable_whenOllamaIsDown() throws Exception {
        when(recipeService.addRecipeFromText("pancakes", null, null)).thenThrow(new ResourceAccessException("connection refused"));

        mockMvc.perform(post("/recipes/from-text")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\": \"pancakes\"}"))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void addRecipeFromFile_returnsCreatedRecipe_andStripsClientSidePathFromFilename() throws Exception {
        byte[] content = "2 eggs".getBytes();
        Recipe recipe = Recipe.builder().id(1L).title("Omelette").sourceType(RecipeSource.FILE).build();
        recipe.setIngredients(List.of(Ingredient.builder().id(1L).name("eggs").recipe(recipe).build()));
        when(recipeService.addRecipeFromFile("omelette.txt", content, null, null)).thenReturn(recipe);

        mockMvc.perform(multipart("/recipes/from-file")
                        .file(new MockMultipartFile("file", "C:\\fakepath\\omelette.txt", "text/plain", content)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sourceType").value("FILE"))
                .andExpect(jsonPath("$.ingredients[0].name").value("eggs"));
    }

    @Test
    void addRecipeFromFile_rejectsEmptyFile() throws Exception {
        mockMvc.perform(multipart("/recipes/from-file")
                        .file(new MockMultipartFile("file", "empty.txt", "text/plain", new byte[0])))
                .andExpect(status().isBadRequest());
    }

    @Test
    void addRecipeFromFile_rejectsRequestWithoutFilePart() throws Exception {
        mockMvc.perform(multipart("/recipes/from-file"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void addRecipeFromFile_returnsUnsupportedMediaType_forUnknownFileTypes() throws Exception {
        when(recipeService.addRecipeFromFile(eq("data.zip"), any(), isNull(), isNull()))
                .thenThrow(new UnsupportedFileTypeException("Unsupported file type"));

        mockMvc.perform(multipart("/recipes/from-file")
                        .file(new MockMultipartFile("file", "data.zip", "application/zip", new byte[]{1})))
                .andExpect(status().isUnsupportedMediaType());
    }

    @Test
    void addRecipeFromFile_returnsUnprocessable_whenNothingCanBeExtracted() throws Exception {
        when(recipeService.addRecipeFromFile(eq("scan.pdf"), any(), isNull(), isNull()))
                .thenThrow(new RecipeExtractionException("No text found"));

        mockMvc.perform(multipart("/recipes/from-file")
                        .file(new MockMultipartFile("file", "scan.pdf", "application/pdf", new byte[]{1})))
                .andExpect(status().isUnprocessableContent());
    }

    @Test
    void listRecipes_returnsAllRecipes() throws Exception {
        Recipe recipe = Recipe.builder()
                .id(1L)
                .title("Pancakes")
                .sourceType(RecipeSource.MANUAL)
                .build();

        when(recipeService.listRecipes()).thenReturn(List.of(recipe));

        mockMvc.perform(get("/recipes"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].title").value("Pancakes"));
    }

    @Test
    void getRecipe_returnsRecipe() throws Exception {
        Recipe recipe = Recipe.builder().id(7L).title("Pancakes").sourceType(RecipeSource.MANUAL).build();
        recipe.setIngredients(List.of(Ingredient.builder().id(1L).name("eggs").recipe(recipe).build()));
        when(recipeService.getRecipe(7L)).thenReturn(recipe);

        mockMvc.perform(get("/recipes/7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(7))
                .andExpect(jsonPath("$.ingredients[0].name").value("eggs"));
    }

    @Test
    void getRecipe_returnsNotFound_whenMissing() throws Exception {
        when(recipeService.getRecipe(9L)).thenThrow(new NoSuchElementException("No recipe with id 9"));

        mockMvc.perform(get("/recipes/9"))
                .andExpect(status().isNotFound());
    }

    @Test
    void deleteRecipe_returnsNoContent_andKeepsShoppingListByDefault() throws Exception {
        mockMvc.perform(delete("/recipes/7"))
                .andExpect(status().isNoContent());

        verify(recipeService).deleteRecipe(7L, false);
    }

    @Test
    void deleteRecipe_passesRemoveFromShoppingListFlag() throws Exception {
        mockMvc.perform(delete("/recipes/7").param("removeFromShoppingList", "true"))
                .andExpect(status().isNoContent());

        verify(recipeService).deleteRecipe(7L, true);
    }

    @Test
    void deleteRecipe_returnsNotFound_whenMissing() throws Exception {
        doThrow(new NoSuchElementException("No recipe with id 9")).when(recipeService).deleteRecipe(9L, false);

        mockMvc.perform(delete("/recipes/9"))
                .andExpect(status().isNotFound());
    }

    @Test
    void addRecipeFromUrl_returnsBadRequest_whenTheUrlPointsAtAPrivateAddress() throws Exception {
        when(recipeService.addRecipeFromUrl("http://169.254.169.254/latest/meta-data/", null, null))
                .thenThrow(new UnsafeUrlException("The URL points to a private or internal network address, so it can't be fetched"));

        mockMvc.perform(post("/recipes/from-url")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\": \"http://169.254.169.254/latest/meta-data/\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("private or internal")));
    }

    @Test
    void addRecipeFromUrl_returnsUnprocessable_whenThePageCannotBeFetched() throws Exception {
        when(recipeService.addRecipeFromUrl("https://example.com/r", null, null))
                .thenThrow(new RecipeExtractionException("Could not fetch recipe page: https://example.com/r (The page answered with HTTP 403)"));

        mockMvc.perform(post("/recipes/from-url")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\": \"https://example.com/r\"}"))
                .andExpect(status().isUnprocessableContent());
    }

    @Test
    void addRecipeFromUrl_rejectsAnOversizedUrlBeforeAnythingElseHappens() throws Exception {
        String huge = "https://example.com/" + "a".repeat(3000);

        mockMvc.perform(post("/recipes/from-url")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\": \"" + huge + "\"}"))
                .andExpect(status().isBadRequest());

        org.mockito.Mockito.verifyNoInteractions(recipeService);
    }

    // --- servings scaling ---

    private Recipe scaledLasagne() {
        Recipe recipe = Recipe.builder().id(3L).title("Lasagne").sourceType(RecipeSource.URL).baseServings(4).servings(6).build();
        recipe.addIngredient(Ingredient.builder().id(1L).name("beef mince").quantity(BigDecimal.valueOf(500)).unit("g").build());
        recipe.addIngredient(Ingredient.builder().id(2L).name("onion").quantity(BigDecimal.ONE).unit("pcs").build());
        return recipe;
    }

    @Test
    void changeServings_returnsTheRecipe_withItsOwnAndItsShoppingAmounts() throws Exception {
        when(recipeService.changeServings(3L, 6, null)).thenReturn(scaledLasagne());

        mockMvc.perform(patch("/recipes/3").contentType(MediaType.APPLICATION_JSON).content("{\"servings\": 6}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.baseServings").value(4))
                .andExpect(jsonPath("$.servings").value(6))
                .andExpect(jsonPath("$.ingredients[0].quantity").value(500))
                .andExpect(jsonPath("$.ingredients[0].shoppingQuantity").value(750))
                .andExpect(jsonPath("$.ingredients[1].quantity").value(1))
                .andExpect(jsonPath("$.ingredients[1].shoppingQuantity").value(2));
    }

    @Test
    void changeServings_passesBaseServingsOn() throws Exception {
        when(recipeService.changeServings(3L, 8, 4)).thenReturn(scaledLasagne());

        mockMvc.perform(patch("/recipes/3").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"servings\": 8, \"baseServings\": 4}"))
                .andExpect(status().isOk());
    }

    @Test
    void changeServings_needsServings() throws Exception {
        mockMvc.perform(patch("/recipes/3").contentType(MediaType.APPLICATION_JSON).content("{\"baseServings\": 4}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void changeServings_ofARecipeThatDoesNotSayWhatItMakes_is400WithAnExplanation() throws Exception {
        when(recipeService.changeServings(3L, 8, null))
                .thenThrow(new IllegalArgumentException("This recipe doesn't say how many servings it makes"));

        mockMvc.perform(patch("/recipes/3").contentType(MediaType.APPLICATION_JSON).content("{\"servings\": 8}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("doesn't say how many servings")));
    }

    @Test
    void changeServings_ofAMissingRecipe_is404() throws Exception {
        when(recipeService.changeServings(9L, 2, null)).thenThrow(new NoSuchElementException("No recipe with id 9"));

        mockMvc.perform(patch("/recipes/9").contentType(MediaType.APPLICATION_JSON).content("{\"servings\": 2}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void addRecipe_passesServingsOn() throws Exception {
        when(recipeService.addRecipe(eq("Lasagne"), eq(RecipeSource.MANUAL), isNull(), any(), eq(6), eq(4)))
                .thenReturn(scaledLasagne());

        mockMvc.perform(post("/recipes").contentType(MediaType.APPLICATION_JSON).content("""
                        {"title": "Lasagne", "baseServings": 4, "servings": 6,
                         "ingredients": [{"name": "beef mince", "quantity": 500, "unit": "g"}]}"""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.servings").value(6));
    }

    @Test
    void addRecipeFromUrl_andFromText_passServingsOn() throws Exception {
        when(recipeService.addRecipeFromUrl("https://example.com/lasagne", 6, null)).thenReturn(scaledLasagne());
        when(recipeService.addRecipeFromText("lasagne", 6, 4)).thenReturn(scaledLasagne());

        mockMvc.perform(post("/recipes/from-url").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\": \"https://example.com/lasagne\", \"servings\": 6}"))
                .andExpect(status().isCreated());
        mockMvc.perform(post("/recipes/from-text").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\": \"lasagne\", \"servings\": 6, \"baseServings\": 4}"))
                .andExpect(status().isCreated());
    }

    @Test
    void addRecipeFromFile_takesServingsAsFormFields() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "lasagne.txt", "text/plain", "500 g beef mince".getBytes());
        when(recipeService.addRecipeFromFile(eq("lasagne.txt"), any(), eq(6), eq(4))).thenReturn(scaledLasagne());

        mockMvc.perform(multipart("/recipes/from-file").file(file).param("servings", "6").param("baseServings", "4"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.ingredients[0].shoppingQuantity").value(750));
    }
}
