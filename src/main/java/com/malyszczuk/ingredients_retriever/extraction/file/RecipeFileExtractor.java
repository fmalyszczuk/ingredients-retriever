package com.malyszczuk.ingredients_retriever.extraction.file;

import com.malyszczuk.ingredients_retriever.agent.OllamaChatClient;
import com.malyszczuk.ingredients_retriever.extraction.RecipeExtractionException;
import com.malyszczuk.ingredients_retriever.extraction.llm.LlmRecipeSupport;
import com.malyszczuk.ingredients_retriever.extraction.text.ExtractedRecipe;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.util.List;

/**
 * Extracts a recipe from an uploaded file. PDF, DOCX and text files are read to text and sent to the
 * text model; images are sent directly to the vision model.
 */
@Component
@RequiredArgsConstructor
public class RecipeFileExtractor {

    // Ollama's default context window is small (4096 tokens on an 8 GB GPU); longer text would be silently cut off.
    static final int MAX_TEXT_CHARS = 8000;

    // Each page is a separate image for the vision model; more than a few makes the request slow and memory-hungry.
    static final int MAX_SCANNED_PDF_PAGES = 3;

    private static final String INSTRUCTIONS = """
            Extract the recipe as JSON.
            - "is_dish": false if there is no recipe (then leave "ingredients" empty), otherwise true.
            - "title": the recipe title as written.
            - "servings": how many servings or portions the recipe says it makes ("Serves 4" is 4), or 0 if it does not say.
            - "ingredients": ONLY the ingredients the recipe lists, with their amounts as written. Do not add ingredients that are not listed.
              - "name": lowercase, singular where natural, no preparation notes (write "onion", not "chopped onion").
              - "quantity": always a positive number. Write fractions as decimals: 1/4 is 0.25, 1/2 is 0.5, 3/4 is 0.75, 1 1/4 is 1.25, 1 1/2 is 1.5. If no amount is given (e.g. "salt to taste"), use a small amount such as 1 tsp.
              - "unit": one of g, kg, ml, l, tsp, tbsp, cup, pcs, or "none". If the written unit is not in this list, convert to the closest one (1 lb is about 450 g, 1 oz is about 30 g).
            """;

    private static final String DOCUMENT_PROMPT = """
            You are a cooking assistant. The text inside the <document> tags contains a recipe, possibly with other text around it.
            %s
            <document>%s</document>
            """;

    private static final String IMAGE_PROMPT = """
            You are a cooking assistant. The attached image or images show a recipe (a screenshot, a photo, or scanned pages in order).
            %s
            """;

    private final DocumentTextReader documentTextReader;
    private final PdfPageRenderer pdfPageRenderer;
    private final OllamaChatClient ollamaChatClient;
    private final ObjectMapper objectMapper;

    public ExtractedRecipe extract(String filename, byte[] content) {
        FileKind kind = FileKind.detect(filename);
        String subject = "file '" + filename + "'";
        String fallbackTitle = stripExtension(filename);

        String json;
        if (kind == FileKind.IMAGE) {
            json = readWithVision(List.of(content));
        } else {
            String text = documentTextReader.read(kind, filename, content).trim();
            if (text.isEmpty()) {
                if (kind != FileKind.PDF) {
                    throw new RecipeExtractionException("No text found in " + subject);
                }
                // A PDF without a text layer is a scan: have the vision model read the rendered pages instead.
                json = readWithVision(pdfPageRenderer.render(content, MAX_SCANNED_PDF_PAGES));
            } else {
                if (text.length() > MAX_TEXT_CHARS) {
                    text = text.substring(0, MAX_TEXT_CHARS);
                }
                json = ollamaChatClient.chatStructured(
                        DOCUMENT_PROMPT.formatted(INSTRUCTIONS, text), LlmRecipeSupport.SCHEMA);
            }
        }

        return LlmRecipeSupport.parse(objectMapper, json, subject, fallbackTitle);
    }

    private String readWithVision(List<byte[]> images) {
        return ollamaChatClient.chatStructuredWithImages(
                IMAGE_PROMPT.formatted(INSTRUCTIONS), images, LlmRecipeSupport.SCHEMA);
    }

    private String stripExtension(String filename) {
        int dot = filename.lastIndexOf('.');
        return dot > 0 ? filename.substring(0, dot) : filename;
    }
}
