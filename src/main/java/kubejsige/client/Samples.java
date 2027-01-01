package kubejsige.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.mojang.serialization.JsonOps;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import org.jetbrains.annotations.Nullable;
import kubejsige.Models;

/** What the recipes of one type have in their fields. A field is known by its path: {@code outputs[].chance}. */
final class Samples {
    /** shortcut: a field that only later recipes have is not offered, raise it when a mod needs more. */
    private static final int MOST = 400;

    private final RegistryOps<JsonElement> ops;
    private final Map<String, Integer> seen = new HashMap<>();
    private final Map<String, JsonElement> examples = new HashMap<>();
    private final Map<String, Set<String>> words = new HashMap<>();
    /** The fields of an object by its path. */
    private final Map<String, Set<String>> keys = new HashMap<>();

    Samples(String type) {
        var serializer = BuiltInRegistries.RECIPE_SERIALIZER.get(ResourceLocation.parse(type));
        // shaped recipes do not know their pattern once they came over the network, so those of the own world are better
        MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();
        RecipeManager recipes = server != null ? server.getRecipeManager() : Minecraft.getInstance().level.getRecipeManager();
        this.ops = (server != null ? server.registryAccess() : Minecraft.getInstance().level.registryAccess()).createSerializationContext(JsonOps.INSTANCE);
        recipes.getRecipes().stream().map(RecipeHolder::value).filter(r -> r.getSerializer() == serializer).limit(MOST).forEach(this::read);
        if (Models.types().contains(type)) { // also for the first model
            this.read(".fabricator_drops", JsonParser.parseString("[{\"id\": \"minecraft:stone\", \"count\": 1}]"));
            this.read(".variants", JsonParser.parseString("[\"minecraft:stone\"]"));
        }
        EditorClient.models.values().stream().filter(json -> json.get("type").getAsString().equals(type)).forEach(json -> this.read("", json));
    }

    private void read(Recipe<?> recipe) {
        try {
            JsonElement json = Recipe.CODEC.encodeStart(this.ops, recipe).getOrThrow(JsonParseException::new);
            json.getAsJsonObject().remove("_kubejs_changed_marker");
            this.read("", json);
        } catch (RuntimeException e) {
            // a recipe that cannot be written tells nothing; the others do
        }
    }

    private void read(String path, JsonElement value) {
        this.seen.merge(path, 1, Integer::sum);
        if (value.isJsonObject()) {
            value.getAsJsonObject().entrySet().forEach(e -> {
                this.keys.computeIfAbsent(path, p -> new TreeSet<>()).add(e.getKey());
                this.read(path + "." + e.getKey(), e.getValue());
            });
        } else if (value.isJsonArray()) {
            value.getAsJsonArray().forEach(e -> this.read(path + "[]", e));
        } else if (value instanceof JsonPrimitive text && text.isString()) {
            this.words.computeIfAbsent(path, p -> new TreeSet<>()).add(text.getAsString());
        }
        if (!this.examples.containsKey(path) || size(value) > size(this.examples.get(path))) {
            this.examples.put(path, value);
        }
    }

    /** The fullest list is the best example, of the rest the first one is as good as any. */
    private static int size(JsonElement value) {
        return value.isJsonArray() ? Math.min(1, value.getAsJsonArray().size()) : 1;
    }

    @Nullable JsonElement example(String path) {
        JsonElement example = this.examples.get(path);
        return example == null ? null : example.deepCopy();
    }

    /** Whether some recipe does without the field. */
    boolean optional(String path, String key) {
        return this.seen.getOrDefault(path + "." + key, 0) < this.seen.getOrDefault(path, 0);
    }

    /** Fields that others have and this object does not. */
    List<String> missing(String path, JsonObject object) {
        return this.keys.getOrDefault(path, Set.of()).stream().filter(k -> !object.has(k)).toList();
    }

    /** What others have written in the field. */
    Set<String> words(String path) {
        return this.words.getOrDefault(path, Set.of());
    }
}
