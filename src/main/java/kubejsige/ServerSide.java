package kubejsige;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.io.IOException;
import java.io.Reader;
import java.nio.file.FileSystemException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.commands.Commands;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.Nullable;
import kubejsige.Net.Request;
import kubejsige.Net.State;
import kubejsige.Script.Change;

/** Reads and writes the script for those who may also use /reload. */
public final class ServerSide {
    /** In place of the type, when a recipe of another script is disabled: then nothing knows it. */
    public static final String OTHER_SCRIPT = "kubejs:script";
    /** The script has changed since the recipes were loaded. */
    static boolean pending;
    /** It has changed since the game last read the scripts, which is some seconds before it has the recipes. */
    static boolean missed;
    /** What the scripts do with tags. Read when the editor opens and after a reload, not with every click. */
    @Nullable private static List<Scripts.Call> calls;

    static void handle(Request request, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        if (!player.hasPermissions(Commands.LEVEL_GAMEMASTERS)) {
            PacketDistributor.sendToPlayer(player, new Net.Failure("Only operators may change recipes."));
            return;
        }
        MinecraftServer server = player.server;
        try {
            if (request.action() == Net.Action.SCRIPT) {
                Map<String, String> scripts = Scripts.read();
                String text = scripts.getOrDefault(request.json(), "");
                PacketDistributor.sendToPlayer(player, new Net.ScriptText(request.json(), text.substring(0, Math.min(text.length(), Net.ScriptText.MAX)), List.copyOf(scripts.keySet())));
                return;
            }
            if (request.action() == Net.Action.LIST) {
                calls = null;
            }
            Script.Content script = Script.read();
            Map<ResourceLocation, Change> changes = script.changes();
            switch (request.action()) {
                case LIST -> files(player, changes);
                case GET -> {
                    PacketDistributor.sendToPlayer(player, new Net.RecipeJson(request.id(), json(server, changes, request.id()).toString()));
                    return;
                }
                case SAVE -> {
                    JsonObject json = JsonParser.parseString(request.json()).getAsJsonObject();
                    if (Models.is(request.id())) {
                        Models.check(server, changes, request.id(), json);
                    } else if (Drops.is(request.id())) {
                        Drops.check(server, json);
                    } else {
                        parse(server.registryAccess(), json);
                    }
                    change(script, request.id(), new Change(replaces(server, changes, request.id()), json));
                }
                case DISABLE -> change(script, request.id(), replaces(server, changes, request.id()) ? new Change(true, null) : null);
                case RESTORE -> {
                    Change old = changes.get(request.id());
                    if (Models.is(request.id()) && old != null && old.replaces() && old.json() == null) {
                        Models.checkAlone(server, changes, request.id(), json(server, changes, request.id()));
                    }
                    change(script, request.id(), null);
                }
                case HIDE -> {
                    script.hidden().add(request.id());
                    write(script);
                }
                case SHOW -> {
                    script.hidden().remove(request.id());
                    write(script);
                }
                case ADD_TAG, REMOVE_TAG, ADD_BLOCK_TAG, REMOVE_BLOCK_TAG -> {
                    boolean add = request.action() == Net.Action.ADD_TAG || request.action() == Net.Action.ADD_BLOCK_TAG;
                    boolean block = request.action() == Net.Action.ADD_BLOCK_TAG || request.action() == Net.Action.REMOVE_BLOCK_TAG;
                    ResourceLocation tag = ResourceLocation.parse(request.json());
                    Map<ResourceLocation, Boolean> tags = script.tagsOf(block, request.id());
                    if (tags.getOrDefault(tag, add) == add) {
                        tags.put(tag, add);
                    } else { // the opposite only takes back what was done
                        tags.remove(tag);
                    }
                    if (tags.isEmpty()) {
                        script.tags(block).remove(request.id());
                    }
                    write(script);
                }
                case RELOAD -> {
                    server.getCommands().performPrefixedCommand(player.createCommandSourceStack(), "reload");
                    return; // the client asks again when the recipes come
                }
            }
            if (Drops.is(request.id())) {
                files(player, changes);
            }
            PacketDistributor.sendToPlayer(player, new Net.Changes(rows(server, changes), List.copyOf(script.hidden()), tags(script), pending,
                    request.action() == Net.Action.SAVE));
        } catch (IOException | RuntimeException e) {
            KubeJsIge.LOGGER.warn("{} of {} failed", request.action(), request.id(), e);
            // the message of these is only the path of the file
            PacketDistributor.sendToPlayer(player, new Net.Failure(e instanceof FileSystemException ? e.toString() : String.valueOf(e.getMessage())));
        }
    }

    private static void change(Script.Content script, ResourceLocation id, @Nullable Change change) throws IOException {
        if (change == null) {
            script.changes().remove(id);
        } else {
            script.changes().put(id, change);
        }
        write(script);
    }

    private static List<Net.Tag> tags(Script.Content script) throws IOException {
        List<Net.Tag> all = new ArrayList<>();
        if (!script.tags().isEmpty() || !script.blockTags().isEmpty()) {
            if (calls == null) {
                calls = Scripts.calls(Scripts.read(), Scripts.packMode());
            }
            script.tags().forEach((id, tags) -> tags.forEach((tag, added) -> all.add(tag(BuiltInRegistries.ITEM, id, tag, added, calls))));
            script.blockTags().forEach((id, tags) -> tags.forEach((tag, added) -> all.add(tag(BuiltInRegistries.BLOCK, id, tag, added, calls))));
        }
        return all;
    }

    /**
     * Compares the change with what the game has. While it was not applied they differ, but it can be said already
     * that a removed tag will be added again: scripts do that after the files with the removed ones were read.
     */
    private static <T> Net.Tag tag(Registry<T> registry, ResourceLocation id, ResourceLocation tag, boolean added, List<Scripts.Call> calls) {
        var holder = registry.getHolder(id);
        Predicate<ResourceLocation> has = t -> holder.isPresent() && holder.get().is(TagKey.create(registry.key(), t));
        String kind = registry.key().location().getPath();
        List<Net.Place> places = holder.isEmpty() || has.test(tag) == added || pending && added ? List.of() : Scripts.find(calls, kind, id, tag, !added, has);
        boolean clash = !places.isEmpty() || !pending && holder.isPresent() && has.test(tag) != added;
        return new Net.Tag(id, kind.equals("block"), tag, added, clash, places);
    }

    private static void write(Script.Content script) throws IOException {
        Script.write(script);
        pending = true;
        missed = true;
    }

    /** Tells the client what it cannot know: the data models, and what mobs drop, as the script has it now. */
    private static void files(ServerPlayer player, Map<ResourceLocation, Change> changes) throws IOException {
        List<Net.Drop> drops = new ArrayList<>();
        for (ResourceLocation id : Drops.all(player.server)) {
            List<String> items = List.of();
            try {
                items = Drops.items(json(player.server, changes, id));
            } catch (RuntimeException e) { // a broken file of some mod
                KubeJsIge.LOGGER.debug("{} cannot be read: {}", id, e.getMessage());
            }
            drops.add(new Net.Drop(id, items));
        }
        PacketDistributor.sendToPlayer(player, new Net.ModelList(
                Models.all(player.server).entrySet().stream().map(e -> new Net.RecipeJson(e.getKey(), e.getValue().toString())).toList(), drops));
    }

    /** Whether there is such a recipe without the script. */
    private static boolean replaces(MinecraftServer server, Map<ResourceLocation, Change> changes, ResourceLocation id) throws IOException {
        Change old = changes.get(id);
        return old != null ? old.replaces() : Script.isFile(id) ? Models.file(server, id).isPresent() : file(server, id).isPresent() || server.getRecipeManager().byKey(id).isPresent();
    }

    private static Optional<Resource> file(MinecraftServer server, ResourceLocation id) {
        return server.getResourceManager().getResource(id.withPath(path -> "recipe/" + path + ".json"));
    }

    /** As the script has it, or else as it is in the game, or else, when it is disabled, as its datapack has it. */
    private static JsonObject json(MinecraftServer server, Map<ResourceLocation, Change> changes, ResourceLocation id) throws IOException {
        Change change = changes.get(id);
        if (change != null && change.json() != null) {
            return change.json();
        }
        if (Models.is(id)) {
            return Models.file(server, id).orElseThrow(() -> new IOException("There is no data model " + id));
        }
        if (Drops.is(id)) {
            return Drops.file(server, id);
        }
        var live = server.getRecipeManager().byKey(id);
        if (live.isPresent()) {
            return encode(server.registryAccess(), live.get().value());
        }
        Resource file = file(server, id).orElseThrow(() -> new IOException("There is no recipe " + id + ". If another script adds it, restore it first."));
        try (Reader reader = file.openAsReader()) {
            JsonObject json = GsonHelper.parse(reader);
            json.remove("neoforge:conditions");
            return json;
        }
    }

    public static JsonObject encode(HolderLookup.Provider registries, Recipe<?> recipe) {
        JsonObject json = Recipe.CODEC.encodeStart(registries.createSerializationContext(JsonOps.INSTANCE), recipe)
                .getOrThrow(JsonParseException::new).getAsJsonObject();
        json.remove("_kubejs_changed_marker"); // some mods keep the whole JSON of a recipe, with what KubeJS noted in it
        return json;
    }

    static Recipe<?> parse(HolderLookup.Provider registries, JsonElement json) {
        return Recipe.CODEC.parse(registries.createSerializationContext(JsonOps.INSTANCE), json).getOrThrow(JsonParseException::new);
    }

    private static List<Net.Row> rows(MinecraftServer server, Map<ResourceLocation, Change> changes) {
        List<Net.Row> rows = new ArrayList<>();
        changes.forEach((id, change) -> {
            String type = OTHER_SCRIPT;
            ItemStack icon = ItemStack.EMPTY;
            try {
                JsonObject json = json(server, changes, id);
                type = GsonHelper.getAsString(json, "type");
                icon = Drops.is(id) ? Drops.icon(id) : Models.is(id) ? Models.icon(id, json, server.registryAccess()) : icon(parse(server.registryAccess(), json), server.registryAccess());
            } catch (IOException | RuntimeException e) {
                KubeJsIge.LOGGER.debug("Changed recipe {} cannot be shown: {}", id, e.getMessage());
            }
            rows.add(new Net.Row(id, type, change.json() == null ? State.DISABLED : change.replaces() ? State.EDITED : State.ADDED, icon,
                    !pending && isClash(server, id, change)));
        });
        return rows;
    }

    /** Whether the game has something else than the script says: KubeJS refused it, or a mod adds the recipe after KubeJS. */
    private static boolean isClash(MinecraftServer server, ResourceLocation id, Change change) {
        var live = server.getRecipeManager().byKey(id);
        boolean there = Drops.is(id) ? Drops.isLoaded(server, id) : Models.is(id) ? Models.isLoaded(id) : live.isPresent();
        if (change.json() == null || !there) {
            return there == (change.json() == null);
        }
        try {
            if (Script.isFile(id)) {
                return !Models.file(server, id).equals(Optional.of(change.json()));
            }
            var registries = server.registryAccess();
            return !encode(registries, live.get().value()).equals(encode(registries, parse(registries, change.json())));
        } catch (IOException | RuntimeException e) {
            return false; // a mod that cannot write its recipe, so there is nothing to compare
        }
    }

    /** What a recipe makes, or what it changes when it makes nothing of its own. */
    public static ItemStack icon(Recipe<?> recipe, HolderLookup.Provider registries) {
        ItemStack result = recipe.getResultItem(registries);
        if (result.isEmpty()) {
            for (Ingredient ingredient : recipe.getIngredients()) {
                if (ingredient.getItems().length > 0) {
                    return ingredient.getItems()[0].copy();
                }
            }
        }
        return result.copy();
    }

    private ServerSide() {}
}
