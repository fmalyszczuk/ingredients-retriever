package com.malyszczuk.ingredients_retriever.extraction;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ServingsParserTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    // How recipe pages actually write recipeYield
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "4                          | 4",
            "4.0                        | 4",
            "\"4\"                      | 4",
            "\"4 servings\"             | 4",
            "\"Serves 4-6\"             | 4",
            "\"12 cookies\"             | 12",
            "[\"6\", \"6 servings\"]    | 6",
            "[\"Makes plenty\", \"8\"]  | 8",
            "1000                       | 1000",
    })
    void parse_readsTheFirstWholeNumber(String json, int expected) {
        assertEquals(expected, ServingsParser.parse(objectMapper.readTree(json)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-2", "1001", "\"Serves 0\"", "\"a few\"", "\"\"", "null", "[]", "{}", "true",
            "\"99999999999999999999 servings\""})
    void parse_leavesAnythingUnusableUnknown(String json) {
        assertNull(ServingsParser.parse(objectMapper.readTree(json)));
    }

    @Test
    void parse_treatsAMissingValueAsUnknown() {
        assertNull(ServingsParser.parse(objectMapper.readTree("{}").path("recipeYield")));
        assertNull(ServingsParser.parse((String) null));
    }
}
