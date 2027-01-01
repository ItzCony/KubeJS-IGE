package kubejsige.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.StreamSupport;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import org.jetbrains.annotations.Nullable;

/**
 * Finds items and fluids in the recipes of any mod by how their JSON looks, and puts others in their place
 * in the same form: {@code "a:b"}, {@code {"item": "a:b"}}, {@code {"id": "a:b", "count": 2}},
 * {@code {"tag": "a:b", "amount": 90}} and the like. What stands beside the name is kept.
 */
public final class Shape {
    /** Fields with what the recipe makes. */
    static final Pattern MADE = Pattern.compile("result|output|product|leftover|drop|remainder");

    enum Is { ITEM, FLUID }

    /** The keys under which an object names its item or fluid. */
    private static final List<String> NAMES = List.of("item", "id", "fluid", "tag", "items", "itemstack", "item_tag", "fluid_tag");
    /** Fields that hold names of other things, some of which are called the same as an item. */
    private static final List<String> OTHER = List.of("type", "entity", "effect", "enchantment", "biome", "dimension", "texture", "sound", "group", "category", "material", "modifier");

    /** What a slot can show for the value, null when it is neither an item nor a fluid. */
    static @Nullable Is of(String key, JsonElement value) {
        if (value.isJsonPrimitive()) {
            return value.getAsJsonPrimitive().isString() ? named(key, value.getAsString(), value.getAsString().startsWith("#"), false) : null;
        }
        if (!value.isJsonObject()) {
            return null;
        }
        JsonObject object = value.getAsJsonObject();
        String name = name(object);
        if (name == null || (plain(name).equals("id") || plain(name).equals("tag")) && isOther(key)) {
            return null;
        }
        return named(plain(name).equals("id") ? key : name, object.get(name).getAsString(), plain(name).endsWith("tag"), object.has("amount"));
    }

    private static @Nullable Is named(String key, String text, boolean tag, boolean amount) {
        ResourceLocation id = ResourceLocation.tryParse(tag && text.startsWith("#") ? text.substring(1) : text);
        if (id == null || text.indexOf(':') < 0 || isOther(key)) {
            return null;
        }
        boolean item = tag ? exists(BuiltInRegistries.ITEM, id) : BuiltInRegistries.ITEM.containsKey(id);
        boolean fluid = tag ? exists(BuiltInRegistries.FLUID, id) : BuiltInRegistries.FLUID.containsKey(id);
        if (key.contains("fluid") || fluid && (amount || !item)) {
            return Is.FLUID;
        }
        return item || tag ? Is.ITEM : null;
    }

    private static boolean isOther(String key) {
        return OTHER.stream().anyMatch(key::contains);
    }

    /** Whether the type in the object is one of an ingredient, which goes away with the ingredient. */
    private static boolean isIngredient(JsonObject object) {
        return object.has("type") && object.get("type").isJsonPrimitive()
            && NeoForgeRegistries.INGREDIENT_TYPES.containsKey(ResourceLocation.tryParse(object.get("type").getAsString()));
    }

    private static <T> boolean exists(Registry<T> registry, ResourceLocation tag) {
        return registry.getTag(TagKey.create(registry.key(), tag)).isPresent();
    }

    /** Some mods write {@code raw:item} for {@code item}. */
    private static String plain(String key) {
        return key.startsWith("raw:") ? key.substring(4) : key;
    }

    /** The key under which the object names what it is. */
    static @Nullable String name(JsonObject object) {
        for (String name : NAMES) {
            for (String key : List.of(name, "raw:" + name)) {
                if (object.has(key) && object.get(key).isJsonPrimitive()) {
                    return key;
                }
            }
        }
        return null;
    }

    /** What the slot does not show and has to have fields of its own: a chance, a count. */
    static List<String> beside(JsonElement value) {
        if (!value.isJsonObject()) {
            return List.of();
        }
        JsonObject object = value.getAsJsonObject();
        String name = name(object);
        return object.keySet().stream().filter(k -> !k.equals(name) && !k.equals("components") && !(k.equals("type") && isIngredient(object))).toList();
    }

    /** Whether there is an item or a fluid anywhere in the value. */
    static boolean holds(String key, JsonElement value) {
        if (value.isJsonArray()) {
            return value.getAsJsonArray().asList().stream().anyMatch(e -> holds(key, e));
        }
        return of(key, value) != null || value.isJsonObject() && value.getAsJsonObject().entrySet().stream().anyMatch(e -> holds(e.getKey(), e.getValue()));
    }

    /** Whether a tag may stand there: not where the recipe has to know the one thing. */
    static boolean takesTag(JsonElement form) {
        if (form.isJsonPrimitive()) {
            return form.getAsString().startsWith("#");
        }
        String name = plain(name(form.getAsJsonObject()));
        return !name.equals("id") && !name.equals("itemstack");
    }

    /** The form with another item in it. */
    static JsonElement item(JsonElement form, ItemStack stack) {
        String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        if (form.isJsonPrimitive()) {
            return new JsonPrimitive(id);
        }
        String name = name(form.getAsJsonObject());
        JsonObject json = without(form, name);
        if (name.startsWith("raw:")) {
            json.addProperty(plain(name).endsWith("tag") ? "raw:item" : name, id);
        } else if (stack.isComponentsPatchEmpty()) {
            json.addProperty(name.equals("id") ? "id" : "item", id);
        } else {
            (name.equals("id") ? Json.result(stack, false) : Json.ingredient(stack)).getAsJsonObject().entrySet().forEach(e -> json.add(e.getKey(), e.getValue()));
        }
        return json;
    }

    static JsonElement fluid(JsonElement form, ResourceLocation id) {
        if (form.isJsonPrimitive()) {
            return new JsonPrimitive(id.toString());
        }
        String name = name(form.getAsJsonObject());
        JsonObject json = without(form, name);
        json.addProperty(plain(name).endsWith("tag") ? name.replace("fluid_tag", "fluid").replaceFirst("tag$", "fluid") : name, id.toString());
        return json;
    }

    /** The form with a tag in it, of items or of fluids. */
    static JsonElement tag(JsonElement form, String id) {
        if (form.isJsonPrimitive()) {
            return new JsonPrimitive("#" + id);
        }
        String name = name(form.getAsJsonObject());
        JsonObject json = without(form, name);
        json.addProperty(plain(name).endsWith("tag") ? name : name.equals("raw:item") ? "raw:item_tag" : "tag", id);
        return json;
    }

    /** Without the old name and what belonged only to it. */
    private static JsonObject without(JsonElement form, String name) {
        JsonObject json = form.getAsJsonObject().deepCopy();
        if (isIngredient(json)) {
            json.remove("type");
        }
        json.remove(name);
        json.remove("components");
        return json;
    }

    /** Whether the field is one of those that say what the thing is; an object has only one of them. */
    static boolean isName(String key) {
        return NAMES.contains(plain(key)) || key.equals("components");
    }

    /** What the tooltip says it is. */
    static String text(JsonElement value) {
        if (value.isJsonPrimitive()) {
            return value.getAsString();
        }
        JsonObject object = value.getAsJsonObject();
        String name = name(object);
        String text = object.get(name).getAsString();
        return (plain(name).endsWith("tag") && !text.startsWith("#") ? "#" : "") + text + (object.has("components") ? " " + object.get("components") : "");
    }

    static List<ItemStack> items(JsonElement value) {
        if (value.isJsonObject() && (value.getAsJsonObject().has("components") || isIngredient(value.getAsJsonObject()))) {
            List<ItemStack> stacks = Json.stacks(value, value.getAsJsonObject().has("id"));
            if (!stacks.isEmpty()) {
                return stacks;
            }
        }
        return all(BuiltInRegistries.ITEM, value).stream().map(ItemStack::new).toList();
    }

    static List<FluidStack> fluids(JsonElement value) {
        return all(BuiltInRegistries.FLUID, value).stream().map(f -> f instanceof FlowingFluid flowing ? flowing.getSource() : f).distinct()
                .map(f -> new FluidStack(f, 1000)).toList();
    }

    private static <T> List<T> all(Registry<T> registry, JsonElement value) {
        String name = value.isJsonObject() ? name(value.getAsJsonObject()) : null;
        String text = name == null ? value.getAsString() : value.getAsJsonObject().get(name).getAsString();
        boolean tag = text.startsWith("#") || name != null && plain(name).endsWith("tag");
        ResourceLocation id = ResourceLocation.tryParse(text.startsWith("#") ? text.substring(1) : text);
        if (id == null) {
            return List.of();
        }
        return tag ? StreamSupport.stream(registry.getTagOrEmpty(TagKey.create(registry.key(), id)).spliterator(), false).map(Holder::value).toList()
            : registry.getOptional(id).stream().toList();
    }

    /** Whether the item is among what the recipe says it makes, however deep. */
    public static boolean makes(JsonElement recipe, Item item) {
        if (recipe.isJsonArray()) {
            return recipe.getAsJsonArray().asList().stream().anyMatch(e -> makes(e, item));
        }
        return recipe.isJsonObject() && recipe.getAsJsonObject().entrySet().stream().anyMatch(e ->
                MADE.matcher(e.getKey()).find() ? contains(e.getKey(), e.getValue(), item) : makes(e.getValue(), item));
    }

    private static boolean contains(String key, JsonElement value, Item item) {
        if (value.isJsonArray()) {
            return value.getAsJsonArray().asList().stream().anyMatch(e -> contains(key, e, item));
        }
        if (of(key, value) == Is.ITEM) {
            return items(value).stream().anyMatch(stack -> stack.is(item));
        }
        return value.isJsonObject() && value.getAsJsonObject().entrySet().stream().anyMatch(e -> contains(e.getKey(), e.getValue(), item));
    }

    private Shape() {}
}
