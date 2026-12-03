package com.malyszczuk.ingredients_retriever;

import com.malyszczuk.ingredients_retriever.support.HttpBrowser;
import com.malyszczuk.ingredients_retriever.support.PostgresIntegrationTest;
import com.malyszczuk.ingredients_retriever.support.RequiresDocker;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Servings scaling against the real database: the shopping list always matches the servings being cooked for. */
@RequiresDocker
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "pantrypal.security.bcrypt-strength=4")
class RecipeServingsIntegrationTest extends PostgresIntegrationTest {

    private static final String PASSWORD = "a very decent passphrase";

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    private HttpBrowser cook;

    @BeforeEach
    void aLoggedInUser() throws Exception {
        jdbc.update("DELETE FROM users");
        cook = new HttpBrowser(port);
        String credentials = "{\"email\": \"cook@example.com\", \"password\": \"" + PASSWORD + "\"}";
        cook.get("/auth/csrf");
        assertEquals(202, cook.sendWithCsrf("POST", "/auth/register", credentials).statusCode());
        assertEquals(200, cook.sendWithCsrf("POST", "/auth/login", credentials).statusCode());
    }

    private long createPancakes(String servingsJson) throws Exception {
        var response = cook.sendWithCsrf("POST", "/recipes", "{\"title\": \"Pancakes\", " + servingsJson
                + " \"ingredients\": [{\"name\": \"flour\", \"quantity\": 200, \"unit\": \"g\"},"
                + " {\"name\": \"eggs\", \"quantity\": 3, \"unit\": \"pcs\"}]}");
        assertEquals(201, response.statusCode(), response.body());
        Matcher id = Pattern.compile("\"id\"\\s*:\\s*(\\d+)").matcher(response.body());
        assertTrue(id.find(), response.body());
        return Long.parseLong(id.group(1));
    }

    private BigDecimal onTheList(String name) {
        List<BigDecimal> quantities = jdbc.queryForList(
                "SELECT quantity FROM shopping_list_items WHERE name = ?", BigDecimal.class, name);
        return quantities.isEmpty() ? null : quantities.getFirst().stripTrailingZeros();
    }

    private void assertList(String flour, String eggs) {
        assertEquals(flour == null ? null : new BigDecimal(flour), onTheList("flour"));
        assertEquals(eggs == null ? null : new BigDecimal(eggs), onTheList("eggs"));
    }

    @Test
    void scaling_up_down_andDeleting_keepTheListRight() throws Exception {
        long id = createPancakes("\"baseServings\": 4, \"servings\": 6,");
        assertList("300", "5");

        assertEquals(200, cook.sendWithCsrf("PATCH", "/recipes/" + id, "{\"servings\": 8}").statusCode());
        assertList("400", "6");

        assertEquals(200, cook.sendWithCsrf("PATCH", "/recipes/" + id, "{\"servings\": 2}").statusCode());
        assertList("100", "2");

        assertEquals(204, cook.sendWithCsrf("DELETE", "/recipes/" + id + "?removeFromShoppingList=true", null).statusCode());
        assertList(null, null);
    }

    @Test
    void scaling_leavesOtherRecipesShareOfAnItemAlone() throws Exception {
        long pancakes = createPancakes("\"baseServings\": 4,");
        assertEquals(201, cook.sendWithCsrf("POST", "/recipes",
                "{\"title\": \"Bread\", \"ingredients\": [{\"name\": \"flour\", \"quantity\": 500, \"unit\": \"g\"}]}").statusCode());
        assertList("700", "3");

        cook.sendWithCsrf("PATCH", "/recipes/" + pancakes, "{\"servings\": 2}");

        assertList("600", "2");
    }

    @Test
    void aRecipeThatDoesNotSayWhatItMakes_needsBaseServings() throws Exception {
        long id = createPancakes("");

        var refused = cook.sendWithCsrf("PATCH", "/recipes/" + id, "{\"servings\": 8}");
        assertEquals(400, refused.statusCode());
        assertTrue(refused.body().contains("baseServings"), refused.body());
        assertList("200", "3");

        var scaled = cook.sendWithCsrf("PATCH", "/recipes/" + id, "{\"servings\": 8, \"baseServings\": 4}");
        assertEquals(200, scaled.statusCode());
        assertTrue(scaled.body().replaceAll("\\s", "").contains("\"baseServings\":4,\"servings\":8"), scaled.body());
        assertList("400", "6");
    }

    @Test
    void creatingWithServingsButNoBase_isRefused_andSavesNothing() throws Exception {
        var response = cook.sendWithCsrf("POST", "/recipes", "{\"title\": \"Pancakes\", \"servings\": 6,"
                + " \"ingredients\": [{\"name\": \"flour\", \"quantity\": 200, \"unit\": \"g\"}]}");

        assertEquals(400, response.statusCode());
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM recipes", Integer.class));
        assertList(null, null);
    }

    @Test
    void outOfRangeServings_areRefused() throws Exception {
        long id = createPancakes("\"baseServings\": 4,");

        assertEquals(400, cook.sendWithCsrf("PATCH", "/recipes/" + id, "{\"servings\": 0}").statusCode());
        assertEquals(400, cook.sendWithCsrf("PATCH", "/recipes/" + id, "{\"servings\": 1001}").statusCode());
        assertList("200", "3");
    }

    @Test
    void theDatabase_refusesServingsWithoutABase() {
        Long userId = jdbc.queryForObject("SELECT id FROM users", Long.class);

        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "INSERT INTO recipes (user_id, title, source_type, created_at, servings) VALUES (?, 'x', 'MANUAL', now(), 4)", userId));
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "INSERT INTO recipes (user_id, title, source_type, created_at, base_servings) VALUES (?, 'x', 'MANUAL', now(), 0)", userId));
    }
}
