package com.malyszczuk.ingredients_retriever.extraction;

import com.malyszczuk.ingredients_retriever.domain.Recipe;
import tools.jackson.databind.JsonNode;

import java.math.BigInteger;
import java.math.RoundingMode;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * How many servings a recipe makes, from what recipe pages and models write: {@code 4}, {@code "4"},
 * {@code "4 servings"}, {@code "Serves 4-6"} (the first number), {@code "12 cookies"} or an array of those.
 * Anything without a usable whole number, or outside 1..{@link Recipe#MAX_SERVINGS}, is unknown (null).
 */
public final class ServingsParser {

    private static final Pattern FIRST_NUMBER = Pattern.compile("\\d+");

    private ServingsParser() {
    }

    public static Integer parse(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        if (node.isNumber()) {
            return inRange(node.decimalValue().setScale(0, RoundingMode.HALF_UP).toBigInteger());
        }
        if (node.isArray()) {
            for (JsonNode element : node) {
                Integer servings = parse(element);
                if (servings != null) {
                    return servings;
                }
            }
            return null;
        }
        return node.isTextual() ? parse(node.asString()) : null;
    }

    public static Integer parse(String text) {
        if (text == null) {
            return null;
        }
        Matcher matcher = FIRST_NUMBER.matcher(text);
        return matcher.find() ? inRange(new BigInteger(matcher.group())) : null;
    }

    private static Integer inRange(BigInteger value) {
        return value.signum() > 0 && value.compareTo(BigInteger.valueOf(Recipe.MAX_SERVINGS)) <= 0 ? value.intValue() : null;
    }
}
