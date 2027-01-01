package kubejsige.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Supplier;
import kubejsige.KubeJsIge;
import kubejsige.Script;
import kubejsige.Net;
import kubejsige.Net.Action;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RecipesUpdatedEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.settings.IKeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyModifier;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/** Opens the screens and passes them what the server says. */
@Mod(value = KubeJsIge.MODID, dist = Dist.CLIENT)
@EventBusSubscriber(modid = KubeJsIge.MODID, value = Dist.CLIENT)
public final class EditorClient {
    private static final String CATEGORY = "key.categories.kubejsige";
    static final KeyMapping OPEN = new KeyMapping("key.kubejsige.open", InputConstants.KEY_F9, CATEGORY);
    /** Active only over an item, so that with an empty hand Ctrl and the wheel still copy a block with its contents. */
    private static final KeyMapping OPEN_ITEM = new KeyMapping("key.kubejsige.open_item", new IKeyConflictContext() {
        @Override
        public boolean isActive() {
            return !pointed().isEmpty();
        }

        @Override
        public boolean conflicts(IKeyConflictContext other) {
            return other == this;
        }
    }, KeyModifier.CONTROL, InputConstants.Type.MOUSE, GLFW.GLFW_MOUSE_BUTTON_MIDDLE, CATEGORY);
    /** The item under the mouse in the lists of JEI, when it is there. */
    static Supplier<ItemStack> inJei = () -> ItemStack.EMPTY;
    /** The item whose recipe opens once the changes are known. */
    private static ItemStack wanted = ItemStack.EMPTY;
    static Map<ResourceLocation, Net.Row> changes = new LinkedHashMap<>();
    /** The data models of Hostile Neural Networks in the game. */
    static Map<ResourceLocation, JsonObject> models = Map.of();
    /** What mobs drop, see {@link kubejsige.Drops#items}. */
    static Map<ResourceLocation, List<String>> drops = Map.of();
    /** The items JEI does not list. */
    static Set<ResourceLocation> hidden = Set.of();
    /** What the script does with the tags of items and of blocks, by the names of both. */
    private static Map<ResourceLocation, Map<ResourceLocation, Net.Tag>> tags = Map.of();
    private static Map<ResourceLocation, Map<ResourceLocation, Net.Tag>> blockTags = Map.of();
    /** What to show in the script the server was asked for. */
    private static List<Net.Place> places = List.of();
    static boolean pending;
    /** The server loads the script. */
    static boolean applying;
    private enum Then { EDIT, COPY, EXPORT }

    /** What is to be done with the recipes the server was asked for. */
    private static final Map<ResourceLocation, Then> ASKED = new HashMap<>();

    /** As in a datapack, so that a folder from here works in {@code kubejs/data} too. */
    static final Path EXPORTS = Backdrop.FOLDER.resolve("export");

    @SubscribeEvent
    static void onKeys(RegisterKeyMappingsEvent event) {
        event.register(OPEN);
        event.register(OPEN_ITEM);
    }

    @SubscribeEvent
    static void onCommands(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("ige").executes(context -> {
            Minecraft.getInstance().tell(EditorClient::open); // after the chat has closed itself
            return 1;
        }));
    }

    @SubscribeEvent
    static void onTick(ClientTickEvent.Post event) {
        while (OPEN.consumeClick()) {
            open();
        }
        while (OPEN_ITEM.consumeClick()) {
            open(pointed());
        }
    }

    @SubscribeEvent
    static void onRecipes(RecipesUpdatedEvent event) {
        if (Minecraft.getInstance().screen instanceof EditorScreen) {
            send(Action.LIST, Net.NONE, "");
        }
    }

    /** Enchantments and the like belong to the world, in another one the items that have them cannot be written. */
    @SubscribeEvent
    static void onLeave(ClientPlayerNetworkEvent.LoggingOut event) {
        PickScreen.RECENT.clear();
    }

    /** The side buttons of the mouse. Back is what Esc does, only it stays in the editor. */
    @SubscribeEvent
    static void onMouse(ScreenEvent.MouseButtonPressed.Pre event) {
        boolean back = event.getButton() == GLFW.GLFW_MOUSE_BUTTON_4;
        if (!(event.getScreen() instanceof EditorScreen screen) || !back && event.getButton() != GLFW.GLFW_MOUSE_BUTTON_5) {
            return;
        }
        event.setCanceled(true);
        if (!(screen instanceof ListScreen list)) {
            if (back) {
                screen.keyPressed(InputConstants.KEY_ESCAPE, 0, 0);
            }
        } else if (back) {
            list.back();
        } else {
            list.forward();
        }
    }

    static void open() {
        open(ItemStack.EMPTY);
    }

    /** @param item what to open the recipe of, as soon as the server has told the changes; nothing for the list alone */
    private static void open(ItemStack item) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        if (!mc.player.hasPermissions(Commands.LEVEL_GAMEMASTERS)) {
            mc.player.displayClientMessage(Component.translatable("kubejsige.no_permission"), true);
            return;
        }
        if (mc.screen != null) {
            mc.player.closeContainer();
        }
        wanted = item.copy();
        mc.setScreen(new ListScreen());
        send(Action.LIST, Net.NONE, "");
    }

    /** The item under the mouse, in JEI or in an inventory, or the one in the hand. Nothing for who may not edit. */
    private static ItemStack pointed() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.screen instanceof EditorScreen || !mc.player.hasPermissions(Commands.LEVEL_GAMEMASTERS)) {
            return ItemStack.EMPTY;
        }
        if (mc.screen == null) {
            return mc.player.getMainHandItem();
        }
        ItemStack listed = inJei.get();
        if (!listed.isEmpty()) {
            return listed;
        }
        Slot slot = mc.screen instanceof AbstractContainerScreen<?> screen ? screen.getSlotUnderMouse() : null;
        return slot == null ? ItemStack.EMPTY : slot.getItem();
    }

    /** In a screen the game does not count the presses of keys. Comes before JEI and the screen. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    static void onItemClicked(ScreenEvent.MouseButtonPressed.Pre event) {
        if (OPEN_ITEM.isActiveAndMatches(InputConstants.Type.MOUSE.getOrCreate(event.getButton()))) {
            open(pointed());
            event.setCanceled(true);
        }
    }

    /** The same when the player has put it on the keyboard; what is typed into a field does not get here. */
    @SubscribeEvent
    static void onItemKey(ScreenEvent.KeyPressed.Post event) {
        if (OPEN_ITEM.isActiveAndMatches(InputConstants.getKey(event.getKeyCode(), event.getScanCode()))) {
            open(pointed());
            event.setCanceled(true);
        }
    }

    static void send(Action action, ResourceLocation id, String json) {
        PacketDistributor.sendToServer(new Net.Request(action, id, json));
    }

    static void export(ResourceLocation id) {
        ASKED.put(id, Then.EXPORT);
        send(Action.GET, id, "");
    }

    static void edit(ResourceLocation id, boolean asCopy) {
        ASKED.put(id, asCopy ? Then.COPY : Then.EDIT);
        send(Action.GET, id, "");
    }

    /** They come before the changes, which show them. */
    public static void models(Net.ModelList payload) {
        models = new HashMap<>();
        drops = new HashMap<>();
        payload.drops().forEach(drop -> drops.put(drop.id(), drop.items()));
        payload.models().forEach(model -> models.put(model.id(), JsonParser.parseString(model.json()).getAsJsonObject()));
    }

    public static void changes(Net.Changes payload) {
        changes = new LinkedHashMap<>();
        payload.rows().forEach(row -> changes.put(row.id(), row));
        hidden = new LinkedHashSet<>(payload.hidden());
        tags = new HashMap<>();
        blockTags = new HashMap<>();
        payload.tags().forEach(tag -> tags(tag.block()).computeIfAbsent(tag.id(), id -> new HashMap<>()).put(tag.tag(), tag));
        pending = payload.pending();
        boolean applied = applying && !pending;
        applying = false;
        Minecraft mc = Minecraft.getInstance();
        if (payload.saved() && mc.screen instanceof EditScreen edit) {
            ListScreen list = ListScreen.from(edit.id);
            mc.setScreen(list);
            list.done(Component.translatable("kubejsige.saved"));
        } else if (mc.screen instanceof ListScreen list) {
            list.refresh();
            if (!wanted.isEmpty()) {
                ItemStack item = wanted;
                wanted = ItemStack.EMPTY;
                list.find(item);
            }
        }
        if (applied && mc.screen instanceof EditorScreen screen) {
            List<String> refused = changes.values().stream().filter(Net.Row::clash).map(row -> row.id().toString()).toList();
            List<String> lost = payload.tags().stream().filter(Net.Tag::clash).map(tag -> "#" + tag.tag() + " - " + tag.id()).toList();
            if (!refused.isEmpty()) {
                screen.fail(Component.translatable("kubejsige.refused", refused.size(), refused.getFirst()));
            } else if (!lost.isEmpty()) {
                screen.fail(Component.translatable("kubejsige.tags_lost", lost.size(), lost.getFirst()));
            } else {
                screen.done(Component.translatable("kubejsige.applied"));
            }
        }
    }

    public static void recipe(Net.RecipeJson payload) {
        Then then = ASKED.remove(payload.id());
        if (then != null && Minecraft.getInstance().screen instanceof ListScreen list) {
            JsonObject json = JsonParser.parseString(payload.json()).getAsJsonObject();
            if (then == Then.EXPORT) {
                write(list, payload.id(), json);
            } else {
                Minecraft.getInstance().setScreen(new EditScreen(then == Then.COPY ? null : payload.id(), json));
            }
        }
    }

    private static void write(ListScreen list, ResourceLocation id, JsonObject json) {
        Path file = EXPORTS.resolve(id.getNamespace()).resolve(Script.isFile(id) ? "" : "recipe").resolve(id.getPath() + ".json").normalize();
        if (file.startsWith(EXPORTS)) { // a name may have .. in it, and it comes from the server
            write(list, file, json);
        } else {
            list.fail(Component.literal("Bad name " + id));
        }
    }

    private static void write(ListScreen list, Path file, JsonObject json) {
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, EditScreen.GSON.toJson(json) + "\n");
            list.done(Component.translatable("kubejsige.exported", FMLPaths.GAMEDIR.get().relativize(file).toString()));
        } catch (IOException e) {
            list.fail(Component.literal(e.toString()));
        }
    }

    /** Writes everything that is disabled or hidden into one file, sorted by mods. */
    static void exportOff(ListScreen list) {
        Map<String, JsonObject> mods = new TreeMap<>();
        changes.values().stream().filter(row -> row.state() == Net.State.DISABLED).sorted(Comparator.comparing(Net.Row::id)).forEach(row -> {
            JsonObject recipe = new JsonObject();
            ResourceLocation mod = row.id();
            if (!row.icon().isEmpty()) {
                mod = BuiltInRegistries.ITEM.getKey(row.icon().getItem());
                recipe.addProperty("item", mod.toString());
            }
            recipe.addProperty("recipe", row.id().toString());
            recipe.addProperty("type", row.type());
            off(mods, mod).getAsJsonArray("disabled").add(recipe);
        });
        hidden.stream().sorted().forEach(item -> off(mods, item).getAsJsonArray("hidden").add(item.toString()));
        if (mods.isEmpty()) {
            list.fail(Component.translatable("kubejsige.nothing_off"));
            return;
        }
        JsonObject all = new JsonObject();
        mods.forEach(all::add);
        write(list, EXPORTS.resolve("disabled_and_hidden.json"), all);
    }

    private static JsonObject off(Map<String, JsonObject> mods, ResourceLocation id) {
        return mods.computeIfAbsent(id.getNamespace(), mod -> {
            JsonObject json = new JsonObject();
            json.addProperty("name", Schema.modName(mod));
            json.add("disabled", new JsonArray());
            json.add("hidden", new JsonArray());
            return json;
        });
    }

    static Map<ResourceLocation, Map<ResourceLocation, Net.Tag>> tags(boolean ofBlocks) {
        return ofBlocks ? blockTags : tags;
    }

    /** Shows the script, or lets one of all be chosen when the name is empty. */
    static void read(String file, List<Net.Place> marked) {
        places = marked;
        send(Action.SCRIPT, Net.NONE, file);
    }

    public static void script(Net.ScriptText payload) {
        if (!(Minecraft.getInstance().screen instanceof EditorScreen)) {
            return; // closed meanwhile
        }
        if (payload.file().isEmpty()) {
            new ChoiceModal(Component.translatable("kubejsige.scripts"), payload.files().stream().map(file -> ScriptScreen.choice(file, "", List.of())).toList(), false).open();
        } else {
            new ScriptScreen(payload.file(), payload.text(), places).open();
        }
    }

    public static void failure(String text) {
        Minecraft mc = Minecraft.getInstance();
        applying = false;
        if (mc.screen instanceof EditorScreen screen) {
            screen.fail(Component.literal(text));
            if (screen instanceof ListScreen list) {
                list.refresh(); // the button of applying works again
            }
        } else if (mc.player != null) {
            mc.player.displayClientMessage(Component.literal(text), false);
        }
    }

    public EditorClient(ModContainer mod) {
        mod.registerConfig(ModConfig.Type.CLIENT, Backdrop.SPEC);
    }
}
