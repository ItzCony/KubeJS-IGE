package kubejsige;

import com.google.common.collect.Iterables;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import java.io.IOException;
import java.io.Reader;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import kubejsige.Script.Change;

/**
 * The data models of Hostile Neural Networks, which say what a mob gives. They are files of a datapack and no recipes,
 * but the editor treats them as such: the name of one is its file, {@code hostilenetworks:data_models/blaze}.
 */
public final class Models {
    private static final String MOD = "hostilenetworks";
    private static final String FOLDER = "data_models/";
    private static final ResourceLocation ITEM = ResourceLocation.fromNamespaceAndPath(MOD, "data_model");
    public static final String MOBS = MOD + ":entity_data_model";
    /** What is a file of a model. Those of blocks are left out of the editor, only what older versions wrote is still read. */
    private static final Set<String> TYPES = Set.of(MOBS, MOD + ":block_data_model");
    /** The pack in which KubeJS has the files of the script. */
    private static final String GENERATED = "KubeJS Virtual Resource Pack [Last, data]";
    /** What a file says when the script disables the model. */
    private static final JsonElement OFF = JsonParser.parseString("{\"neoforge:conditions\": [{\"type\": \"neoforge:false\"}]}");

    /** The kinds of models to edit, none without the mod. */
    public static Set<String> types() {
        return ModList.get().isLoaded(MOD) ? Set.of(MOBS) : Set.of();
    }

    public static boolean is(ResourceLocation id) {
        return id.getPath().startsWith(FOLDER);
    }

    /** The name for a new recipe or model, which for a model says where its file is. */
    public static ResourceLocation name(String type, ResourceLocation id) {
        return TYPES.contains(type) && !is(id) ? id.withPrefix(FOLDER) : id;
    }

    private static ResourceLocation inMod(ResourceLocation id) {
        return id.withPath(path -> path.substring(FOLDER.length()));
    }

    /** The mod is not needed to build or to play, so it is asked by names. */
    private static Object ask(String method) throws ReflectiveOperationException {
        Object registry = Class.forName("dev.shadowsoffire.hostilenetworks.data.DataModelRegistry").getField("INSTANCE").get(null);
        return registry.getClass().getMethod(method).invoke(registry);
    }

    /** The models in the game, without those whose mob is not there. */
    @SuppressWarnings("unchecked")
    private static Set<ResourceLocation> loaded() {
        if (ModList.get().isLoaded(MOD)) {
            try {
                return (Set<ResourceLocation>) ask("getKeys");
            } catch (ReflectiveOperationException e) {
                KubeJsIge.LOGGER.warn("The data models of this version of Hostile Neural Networks cannot be read", e);
            }
        }
        return Set.of();
    }

    static boolean isLoaded(ResourceLocation id) {
        return loaded().contains(inMod(id));
    }

    /** As the game reads it, or when the script disables it, as it was before. What the script made of it once is out of date when the script has changed since. */
    static Optional<JsonObject> file(MinecraftServer server, ResourceLocation id) throws IOException {
        return file(server, id, ServerSide.pending ? GENERATED : "");
    }

    /** @param without the name of a pack that is left out */
    private static Optional<JsonObject> file(MinecraftServer server, ResourceLocation id, String without) throws IOException {
        for (Resource file : server.getResourceManager().getResourceStack(id.withSuffix(".json")).reversed()) {
            if (file.sourcePackId().equals(without)) {
                continue;
            }
            try (Reader reader = file.openAsReader()) {
                JsonObject json = GsonHelper.parse(reader);
                if (!json.equals(OFF)) {
                    if (!json.has("type")) {
                        json.addProperty("type", Drops.is(id) ? Drops.TYPE : MOBS);
                    }
                    return Optional.of(json);
                }
            }
        }
        return Optional.empty();
    }

    static Map<ResourceLocation, JsonObject> all(MinecraftServer server) throws IOException {
        Map<ResourceLocation, JsonObject> all = new HashMap<>();
        for (ResourceLocation model : loaded()) {
            ResourceLocation id = model.withPrefix(FOLDER);
            file(server, id).filter(json -> !json.has("block")).ifPresent(json -> all.put(id, json));
        }
        return all;
    }

    /** @throws IOException when the mod would refuse the model or a part of it */
    static void check(MinecraftServer server, Map<ResourceLocation, Change> changes, ResourceLocation id, JsonObject json) throws IOException {
        try {
            ((Codec<?>) ask("elementCodec")).parse(server.registryAccess().createSerializationContext(JsonOps.INSTANCE), json).getOrThrow(JsonParseException::new);
        } catch (ReflectiveOperationException e) {
            throw new IOException("The data model cannot be checked: " + e, e);
        }
        for (JsonElement drop : Iterables.concat(json.getAsJsonArray("fabricator_drops"), List.of(json.get("base_drop")))) {
            int count = GsonHelper.getAsInt(drop.getAsJsonObject(), "count", 1);
            if (count < 1 || count > 99) { // the mod would make one of it, and say nothing
                throw new IOException("The count " + count + " is not from 1 to 99.");
            }
        }
        List<String> all = of(json);
        for (String one : all) {
            if (Collections.frequency(all, one) > 1) {
                throw new IOException(one + " is in the data model twice.");
            }
        }
        checkAlone(server, changes, id, json);
    }

    /** @throws IOException when there is another model of the mob: the mod takes only one, and which one is up to chance */
    static void checkAlone(MinecraftServer server, Map<ResourceLocation, Change> changes, ResourceLocation id, JsonObject json) throws IOException {
        Map<ResourceLocation, JsonObject> others = new HashMap<>();
        for (ResourceLocation model : loaded()) { // as they are without the script, which may have changed since
            ResourceLocation other = model.withPrefix(FOLDER);
            file(server, other, GENERATED).ifPresent(its -> others.put(other, its));
        }
        changes.forEach((other, change) -> {
            if (is(other)) {
                others.put(other, change.json());
            }
        });
        others.remove(id);
        List<String> mine = of(json);
        Registry<?> kind = json.has("block") ? BuiltInRegistries.BLOCK : BuiltInRegistries.ENTITY_TYPE;
        for (var other : others.entrySet()) {
            JsonObject its = other.getValue();
            if (its != null && its.has("block") == json.has("block") && !(its.has("attunement") && json.has("attunement"))) {
                Optional<String> both = of(its).stream().filter(name -> mine.contains(name) && kind.containsKey(ResourceLocation.parse(name))).findFirst();
                if (both.isPresent()) {
                    throw new IOException(both.get() + " already has the data model " + other.getKey() + ". Choose another one, or disable that model first.");
                }
            }
        }
    }

    /** The mobs or blocks of the model. */
    public static List<String> of(JsonObject json) {
        return Stream.concat(Stream.of("entity", "block").filter(json::has).map(json::get), GsonHelper.getAsJsonArray(json, "variants", new JsonArray()).asList().stream())
                .map(Models::name).toList();
    }

    private static String main(JsonObject json) {
        return name(json.get(json.has("block") ? "block" : "entity"));
    }

    /** A block may be written with an item that stands for it. */
    private static String name(JsonElement one) {
        return one.isJsonObject() ? GsonHelper.getAsString(one.getAsJsonObject(), "block") : one.getAsString();
    }

    /** The item of the model. It has the name with it, as the mod does not know that of a model which is not in the game. */
    public static ItemStack icon(ResourceLocation id, JsonObject json, HolderLookup.Provider registries) {
        var ops = registries.createSerializationContext(JsonOps.INSTANCE);
        JsonObject components = new JsonObject();
        components.addProperty(ITEM.toString(), inMod(id).toString());
        JsonObject item = new JsonObject();
        item.addProperty("id", ITEM.toString());
        item.add("components", components);
        ItemStack icon = ItemStack.CODEC.parse(ops, item).result().orElse(ItemStack.EMPTY);
        if (!icon.isEmpty()) {
            Component name = Optional.ofNullable(json.get("name")).flatMap(text -> ComponentSerialization.CODEC.parse(ops, text).result())
                    .orElseGet(() -> json.has("block") ? BuiltInRegistries.BLOCK.get(ResourceLocation.parse(main(json))).getName()
                            : BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.parse(main(json))).getDescription());
            icon.set(DataComponents.ITEM_NAME, Component.translatable("item." + MOD + ".data_model", name));
        }
        return icon;
    }

    /** Whether the item is a data model or a prediction of the model with this icon. */
    public static boolean isOf(ItemStack icon, ItemStack item) {
        var model = BuiltInRegistries.DATA_COMPONENT_TYPE.get(ITEM);
        return model != null && item.has(model) && item.get(model).equals(icon.get(model));
    }

    private Models() {}
}
