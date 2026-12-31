package kubejsige.client;

import com.google.common.collect.ImmutableBiMap;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;
import org.jetbrains.annotations.Nullable;

/** The table of a crafting recipe: how big it is, and the pattern and the key as its cells. */
public final class Grid {
    /** The side of the biggest table. */
    public static final int MOST = 9;
    /** The tables of Avaritia by the tier of their recipes, from 1: they have a side of 3, 5, 7 and 9. */
    static final List<String> TABLES = List.of("avaritia:sculk_crafting_table", "avaritia:nether_crafting_table", "avaritia:end_crafting_table", "avaritia:extreme_crafting_table");
    /** The recipes made in them, and whether the places of the ingredients matter. */
    static final Map<String, Boolean> AVARITIA = Map.of("avaritia:shaped_table", true, "avaritia:no_consume_catalyst_shaped", true,
            "avaritia:shapeless_table", false, "avaritia:infinity_catalyst", false, "avaritia:eternal_singularity", false);
    /** The shaped recipes, and those of the same table where the places do not matter. */
    static final ImmutableBiMap<String, String> SHAPELESS = ImmutableBiMap.of("minecraft:crafting_shaped", "minecraft:crafting_shapeless",
            "thaumcraft:arcane_shaped", "thaumcraft:arcane_shapeless", "avaritia:shaped_table", "avaritia:shapeless_table");
    /** What the key uses, enough for a table full of different things. */
    private static final String LETTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789!#$%&()*+,-./:;<=>?@";

    /** Whether the recipe is shaped and no bigger than the biggest table. */
    public static boolean fits(JsonObject recipe) {
        return recipe.has("pattern") && recipe.get("pattern").isJsonArray() && recipe.has("key") && recipe.get("key").isJsonObject()
            && recipe.getAsJsonArray("pattern").asList().stream().allMatch(JsonElement::isJsonPrimitive) && need(recipe) <= MOST;
    }

    /** The rows of the pattern, none when it was written by hand and is not one. */
    private static List<String> rows(JsonObject recipe) {
        return recipe.get("pattern") instanceof JsonArray pattern && recipe.get("key") instanceof JsonObject
            ? pattern.asList().stream().filter(JsonElement::isJsonPrimitive).map(JsonElement::getAsString).toList() : List.of();
    }

    private static int width(List<String> rows) {
        return rows.stream().mapToInt(String::length).max().orElse(0);
    }

    /** The smallest side that holds what is in the recipe. */
    static int need(JsonObject recipe) {
        List<String> rows = rows(recipe);
        return rows.isEmpty() && recipe.get("ingredients") instanceof JsonArray list ? (int) Math.ceil(Math.sqrt(list.size())) : Math.max(rows.size(), width(rows));
    }

    /** The table of Avaritia that makes the recipe; the biggest one where the recipe does not say. */
    static @Nullable String table(JsonObject recipe) {
        if (!AVARITIA.containsKey(recipe.get("type").getAsString())) {
            return null;
        }
        int tier = recipe.get("tier") instanceof JsonPrimitive number && number.isNumber() ? number.getAsInt() : 0;
        return TABLES.get(tier < 1 || tier > TABLES.size() ? TABLES.size() - 1 : tier - 1);
    }

    static int size(String table) {
        return 2 * TABLES.indexOf(table) + 3;
    }

    /** The side of the table to draw. shortcut: tables of other mods are 3 or 9 wide, name them here as those of Avaritia when it matters. */
    static int size(JsonObject recipe) {
        String table = table(recipe);
        int need = need(recipe);
        return table != null ? Math.max(size(table), need) : need <= 3 ? 3 : MOST;
    }

    /** A new recipe for a table of Avaritia, with nothing on it. */
    static JsonObject fresh(String type) {
        JsonObject recipe = new JsonObject();
        recipe.addProperty("type", type);
        if (type.endsWith("_table")) {
            recipe.addProperty("tier", TABLES.size());
        }
        return recipe;
    }

    /** In a table bigger than the common one the pattern is in the middle, as Avaritia shows it. */
    public static JsonElement[] read(JsonObject recipe, int size) {
        List<String> rows = rows(recipe);
        if (rows.isEmpty() && recipe.get("ingredients") instanceof JsonArray list) {
            return Arrays.copyOf(list.asList().toArray(JsonElement[]::new), size * size);
        }
        JsonElement[] cells = new JsonElement[size * size];
        int top = size > 3 ? (size - rows.size()) / 2 : 0;
        int left = size > 3 ? (size - width(rows)) / 2 : 0;
        for (int row = 0; row < rows.size(); row++) {
            for (int column = 0; column < rows.get(row).length(); column++) {
                cells[(top + row) * size + left + column] = recipe.getAsJsonObject("key").get(rows.get(row).substring(column, column + 1));
            }
        }
        return cells;
    }

    /** Leaves out empty rows and columns at the edges, as the game does when it reads them. */
    public static void write(JsonObject recipe, JsonElement[] cells, int size) {
        int top = size;
        int bottom = -1;
        int left = size;
        int right = -1;
        Map<JsonElement, Character> letters = new LinkedHashMap<>();
        for (int i = 0; i < cells.length; i++) {
            if (cells[i] != null) {
                top = Math.min(top, i / size);
                bottom = i / size;
                left = Math.min(left, i % size);
                right = Math.max(right, i % size);
                letters.putIfAbsent(cells[i], LETTERS.charAt(letters.size()));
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
                JsonElement cell = cells[row * size + column];
                line.append(cell == null ? ' ' : letters.get(cell));
            }
            pattern.add(line.toString());
        }
        JsonObject key = new JsonObject();
        letters.forEach((cell, letter) -> key.add(letter.toString(), cell));
        recipe.add("pattern", pattern);
        recipe.add("key", key);
    }

    /** The ingredients of a recipe where their places do not matter. */
    public static void writeList(JsonObject recipe, JsonElement[] cells) {
        JsonArray list = new JsonArray();
        Stream.of(cells).filter(Objects::nonNull).forEach(list::add);
        if (list.isEmpty()) {
            recipe.remove("ingredients");
        } else {
            recipe.add("ingredients", list);
        }
    }

    private Grid() {}
}
