package kubejsige.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.mojang.serialization.JsonOps;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import org.jetbrains.annotations.Nullable;

/** Ingredients and results as recipes write them. */
final class Json {
    static RegistryOps<JsonElement> ops() {
        return Minecraft.getInstance().level.registryAccess().createSerializationContext(JsonOps.INSTANCE);
    }

    static JsonElement tag(ResourceLocation tag) {
        JsonObject json = new JsonObject();
        json.addProperty("tag", tag.toString());
        return json;
    }

    /** An item, with its components when it is not a plain one. */
    static JsonElement ingredient(ItemStack stack) {
        JsonObject json = new JsonObject();
        String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        JsonObject components = new JsonObject();
        DataComponentPatch.CODEC.encodeStart(ops(), stack.getComponentsPatch()).result().ifPresent(all -> all.getAsJsonObject().entrySet().stream()
                .filter(e -> !e.getKey().startsWith("!")).forEach(e -> components.add(e.getKey(), e.getValue())));
        if (components.isEmpty()) {
            json.addProperty("item", id);
        } else {
            json.addProperty("type", "neoforge:components");
            json.addProperty("items", id);
            json.add("components", components);
        }
        return json;
    }

    static JsonElement result(ItemStack stack, boolean counted) {
        JsonObject json = ItemStack.CODEC.encodeStart(ops(), stack).getOrThrow().getAsJsonObject();
        if (!counted) {
            json.remove("count");
        }
        return json;
    }

    /** Either of the two. A plain list cannot hold ingredients that have a type, a compound one can. */
    static JsonElement either(@Nullable JsonElement old, JsonElement added) {
        if (old == null) {
            return added;
        }
        JsonArray all = new JsonArray();
        if (old.isJsonArray()) {
            all.addAll(old.getAsJsonArray());
        } else if (old.getAsJsonObject().has("children")) {
            all.addAll(old.getAsJsonObject().getAsJsonArray("children"));
        } else {
            all.add(old);
        }
        if (!all.contains(added)) {
            all.add(added);
        }
        if (all.asList().stream().noneMatch(e -> e.isJsonObject() && e.getAsJsonObject().has("type"))) {
            return all;
        }
        JsonObject compound = new JsonObject();
        compound.add("type", new JsonPrimitive("neoforge:compound"));
        compound.add("children", all);
        return compound;
    }

    static List<ItemStack> stacks(JsonElement json, boolean result) {
        if (result) {
            return ItemStack.CODEC.parse(ops(), json).result().map(List::of).orElse(List.of());
        }
        return Ingredient.CODEC.parse(ops(), json).result().map(i -> List.of(i.getItems())).orElse(List.of());
    }

    /** What the tooltip says an ingredient is. */
    static List<String> names(JsonElement json) {
        List<String> names = new ArrayList<>();
        if (json.isJsonArray()) {
            json.getAsJsonArray().forEach(e -> names.addAll(names(e)));
        } else if (json.isJsonPrimitive()) {
            names.add(json.getAsString());
        } else if (json.isJsonObject()) {
            JsonObject object = json.getAsJsonObject();
            if (object.has("children")) {
                return names(object.get("children"));
            }
            for (String key : List.of("tag", "item", "items", "id")) {
                if (object.has(key)) {
                    String name = object.get(key).isJsonPrimitive() ? object.get(key).getAsString() : object.get(key).toString();
                    names.add((key.equals("tag") ? "#" : "") + name + (object.has("components") ? " " + object.get("components") : ""));
                }
            }
        }
        return names;
    }

    private Json() {}
}
