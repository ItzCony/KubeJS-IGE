package kubejsige;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.mojang.serialization.JsonOps;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootTable;

/**
 * What mobs drop. These are files of a datapack as {@link Models} are, and the name of one is its file too:
 * {@code minecraft:loot_table/entities/zombie}.
 */
public final class Drops {
    /** What stands for the type of a recipe. */
    public static final String TYPE = "minecraft:entity";
    private static final String TABLES = "loot_table/";
    private static final String FOLDER = TABLES + "entities/";

    public static boolean is(ResourceLocation id) {
        return id.getPath().startsWith(FOLDER);
    }

    /** All mobs, also those that drop nothing, and the tables for only some of a mob, such as the sheep of one color. */
    static Set<ResourceLocation> all(MinecraftServer server) {
        Set<ResourceLocation> all = new TreeSet<>();
        for (EntityType<?> mob : BuiltInRegistries.ENTITY_TYPE) {
            if (mob.canSummon() && DefaultAttributes.hasSupplier(mob) && mob.getDefaultLootTable() != BuiltInLootTables.EMPTY) {
                all.add(mob.getDefaultLootTable().location().withPrefix(TABLES));
            }
        }
        server.reloadableRegistries().getKeys(Registries.LOOT_TABLE).forEach(table -> all.add(table.withPrefix(TABLES)));
        all.removeIf(id -> !is(id) || id.getPath().equals(FOLDER + "armor_stand")); // these fall apart without their table
        return all;
    }

    static boolean isLoaded(MinecraftServer server, ResourceLocation id) {
        return server.reloadableRegistries().getKeys(Registries.LOOT_TABLE).contains(id.withPath(path -> path.substring(TABLES.length())));
    }

    /** As {@link Models#file}, and for a mob that has no file a table with nothing in it. */
    static JsonObject file(MinecraftServer server, ResourceLocation id) throws IOException {
        Optional<JsonObject> file = Models.file(server, id);
        if (file.isPresent()) {
            return file.get();
        }
        JsonObject none = new JsonObject();
        none.addProperty("type", TYPE);
        return none;
    }

    /** @throws JsonParseException when the game would refuse it */
    static void check(MinecraftServer server, JsonObject json) {
        LootTable.DIRECT_CODEC.parse(server.registryAccess().createSerializationContext(JsonOps.INSTANCE), json).getOrThrow(JsonParseException::new);
    }

    /** The names of the items in it, of the tags with # and of other tables, each once. */
    public static List<String> items(JsonObject table) {
        Set<String> found = new LinkedHashSet<>();
        items(table, found);
        return new ArrayList<>(found);
    }

    private static void items(JsonElement in, Set<String> found) {
        if (in instanceof JsonArray list) {
            list.forEach(one -> items(one, found));
        } else if (in instanceof JsonObject object) {
            for (String key : List.of("name", "value")) {
                if (object.has(key) && object.get(key).isJsonPrimitive()) {
                    found.add((object.has("expand") ? "#" : "") + object.get(key).getAsString());
                }
            }
            for (String key : List.of("pools", "entries", "children", "value")) {
                items(object.get(key), found);
            }
        }
    }

    /** @return the name of the mob whose table it is, or else what it is called in the file */
    public static String name(String table) {
        ResourceLocation id = ResourceLocation.tryParse(table);
        return id != null && id.getPath().startsWith("entities/") ? icon(id.withPrefix(TABLES)).getHoverName().getString() : table;
    }

    /** The egg of the mob, with its name. */
    public static ItemStack icon(ResourceLocation id) {
        String path = id.getPath().substring(FOLDER.length());
        String mob = path;
        Optional<EntityType<?>> type = BuiltInRegistries.ENTITY_TYPE.getOptional(id.withPath(mob));
        while (type.isEmpty() && mob.contains("/")) { // sheep/white
            mob = mob.substring(0, mob.lastIndexOf('/'));
            type = BuiltInRegistries.ENTITY_TYPE.getOptional(id.withPath(mob));
        }
        SpawnEggItem egg = type.map(SpawnEggItem::byId).orElse(null);
        ItemStack icon = new ItemStack(egg == null ? Items.BONE : egg);
        String rest = type.isEmpty() ? path : path.substring(mob.length()).replaceFirst("^/", "");
        Component name = type.map(EntityType::getDescription).orElse(Component.empty());
        icon.set(DataComponents.ITEM_NAME, rest.isEmpty() ? name : name.copy().append((type.isEmpty() ? "%s" : " (%s)").formatted(rest.replace('_', ' '))));
        return icon;
    }

    private Drops() {}
}
