package kubejsige.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.LinkedHashMap;
import java.util.Map;

/** The pattern and the key of a shaped recipe as nine cells. */
final class Grid {
    /** Whether the recipe is shaped and no bigger than the table. */
    static boolean fits(JsonObject recipe) {
        return recipe.has("pattern") && recipe.get("pattern").isJsonArray() && recipe.has("key") && recipe.get("key").isJsonObject()
            && recipe.getAsJsonArray("pattern").size() <= 3 && recipe.getAsJsonArray("pattern").asList().stream().allMatch(line -> line.isJsonPrimitive() && line.getAsString().length() <= 3);
    }

    static JsonElement[] read(JsonObject recipe) {
        JsonElement[] cells = new JsonElement[9];
        if (recipe.has("pattern") && recipe.has("key")) {
            JsonArray pattern = recipe.getAsJsonArray("pattern");
            for (int row = 0; row < Math.min(3, pattern.size()); row++) {
                String line = pattern.get(row).getAsString();
                for (int column = 0; column < Math.min(3, line.length()); column++) {
                    cells[row * 3 + column] = recipe.getAsJsonObject("key").get(String.valueOf(line.charAt(column)));
                }
            }
        }
        return cells;
    }

    /** Leaves out empty rows and columns at the edges, as the game does when it reads them. */
    static void write(JsonObject recipe, JsonElement[] cells) {
        int top = 3;
        int bottom = -1;
        int left = 3;
        int right = -1;
        Map<JsonElement, Character> letters = new LinkedHashMap<>();
        for (int i = 0; i < 9; i++) {
            if (cells[i] != null) {
                top = Math.min(top, i / 3);
                bottom = i / 3;
                left = Math.min(left, i % 3);
                right = Math.max(right, i % 3);
                letters.putIfAbsent(cells[i], (char) ('A' + letters.size()));
            }
        }
        recipe.remove("pattern");
        recipe.remove("key");
        if (letters.isEmpty()) {
            return;
        }
        JsonArray pattern = new JsonArray();
        for (int row = top; row <= bottom; row++) {
            StringBuilder line = new StringBuilder();
            for (int column = left; column <= right; column++) {
                JsonElement cell = cells[row * 3 + column];
                line.append(cell == null ? ' ' : letters.get(cell));
            }
            pattern.add(line.toString());
        }
        JsonObject key = new JsonObject();
        letters.forEach((cell, letter) -> key.add(letter.toString(), cell));
        recipe.add("pattern", pattern);
        recipe.add("key", key);
    }

    private Grid() {}
}
