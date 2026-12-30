package com.arzh.vexor.dynamicfix.core.config;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonReader;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads which config-screen category each option belongs to from the bundled
 * JSON table, keeping the categories in file order.
 */
public class OptionCategories {

    private static String fallbackCategory = "default";
    private static final Map<String, String> categoryOfOption = new HashMap<>();
    private static final List<String> orderedCategories = new ArrayList<>();

    public static void load() {
        try (InputStream stream = OptionCategories.class.getResourceAsStream("/vexor/option_categories.json")) {
            if (stream == null) {
                throw new FileNotFoundException("option_categories.json");
            }
            JsonObject root = new JsonParser()
                    .parse(new JsonReader(new InputStreamReader(stream, StandardCharsets.UTF_8)))
                    .getAsJsonObject();
            fallbackCategory = root.get("default").getAsString();
            for (Map.Entry<String, JsonElement> category : root.get("categories").getAsJsonObject().entrySet()) {
                orderedCategories.add(category.getKey());
                category.getValue().getAsJsonArray()
                        .forEach(option -> categoryOfOption.put(option.getAsString(), category.getKey()));
            }
        } catch (IOException | RuntimeException failure) {
            failure.printStackTrace();
            orderedCategories.clear();
            categoryOfOption.clear();
            orderedCategories.add("default");
        }
    }

    public static List<String> getCategoriesInOrder() {
        return Collections.unmodifiableList(orderedCategories);
    }

    /**
     * An unlisted option inherits the category of its parent name (everything
     * before the last dot); a name with no parent falls back to the default.
     */
    public static String getCategoryForOption(String optionName) {
        String category = categoryOfOption.get(optionName);
        if (category != null) {
            return category;
        }
        int lastDot = optionName.lastIndexOf('.');
        return lastDot > 0 ? getCategoryForOption(optionName.substring(0, lastDot)) : fallbackCategory;
    }
}
