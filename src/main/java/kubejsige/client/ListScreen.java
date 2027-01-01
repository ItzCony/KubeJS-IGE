package kubejsige.client;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.ItemLike;
import org.jetbrains.annotations.Nullable;
import kubejsige.Drops;
import kubejsige.Models;
import kubejsige.Net.Action;
import kubejsige.Net.State;
import kubejsige.Script;
import kubejsige.Net;
import kubejsige.ServerSide;
import kubejsige.client.ChoiceModal.Choice;
import kubejsige.client.Ui.Icon;
import kubejsige.client.UiButton.Style;

/** The types on the left, the recipes of one of them on cards. */
final class ListScreen extends EditorScreen {
    /** Two rows above the types. */
    private static final String ALL = "";
    private static final String CHANGED = "changed";
    /** The items that JEI does not list, instead of recipes. */
    private static final String HIDDEN = "hidden";
    /** The items whose tags the script changes. */
    private static final String TAGS = "tags";
    /** The same for blocks; both are listed together. */
    private static final String BLOCK_TAGS = "block_tags";

    // kept between openings
    private static String type = ALL;
    /** The types shown before this one, and those the player went back from. The last of both is on top. */
    private static final Deque<String> BEHIND = new ArrayDeque<>();
    private static final Deque<String> AHEAD = new ArrayDeque<>();
    /** The recipe the player went back from last, which comes after all types. */
    @Nullable private static ResourceLocation leftRecipe;
    private static String filter = "";
    private static double cardsAt;
    @Nullable private static ResourceLocation chosen;

    private record Shown(ResourceLocation id, String type, ItemStack icon, @Nullable State state) {}

    /** @param type the type, or a mod with a colon behind it */
    private record Row(String type, Component name, ItemStack icon, int count) {}

    private Map<String, List<Shown>> recipes = new LinkedHashMap<>();
    private final List<Row> rows = new ArrayList<>();
    private List<Shown> shown = List.of();
    private int total;
    private Types types;
    private Cards cards;
    private UiButton apply;
    private UiButton create;
    private UiButton hide;
    private UiButton tag;
    private UiButton blockTag;
    private int side;

    ListScreen() {
        super(Component.translatable("kubejsige.title"));
    }

    @Override
    protected void init() {
        int w = Math.min(this.width - 12, 760);
        int h = Math.min(this.height - 12, 460);
        this.panel((this.width - w) / 2, (this.height - h) / 2, w, h);
        this.side = Math.clamp(w * 3 / 10, 112, 170);
        int right = this.left + w - 8;
        int bottom = this.top + h - 8;
        int main = this.left + this.side + 14;

        this.addRenderableWidget(new UiButton(Style.QUIET, Icon.CLOSE, Component.translatable("gui.done"), false, this::onClose).at(right - 18, this.top + 7));
        this.create = new UiButton(Style.MAIN, Icon.PLUS, Component.translatable("kubejsige.create"), true, this::create);
        this.addRenderableWidget(this.create.at(right - 90 - this.create.getWidth(), this.top + 7));
        this.hide = new UiButton(Style.MAIN, Icon.EYE_OFF, Component.translatable("kubejsige.hide_item"), true, () -> new PickScreen(
                Component.translatable("kubejsige.hide_item"), (stack, more) -> EditorClient.send(Action.HIDE, BuiltInRegistries.ITEM.getKey(stack.getItem()), ""), null, null).open());
        this.addRenderableWidget(this.hide.at(right - 90 - this.hide.getWidth(), this.top + 7));
        this.blockTag = new UiButton(Style.MAIN, Icon.TAG, Component.translatable("kubejsige.block"), true, ListScreen::pickBlock);
        this.blockTag.setTooltip(Tooltip.create(Component.translatable("kubejsige.tag_block")));
        this.addRenderableWidget(this.blockTag.at(right - 90 - this.blockTag.getWidth(), this.top + 7));
        this.tag = new UiButton(Style.MAIN, Icon.TAG, Component.translatable("kubejsige.item"), true, () -> new PickScreen(
                Component.translatable("kubejsige.tag_item"), (stack, more) -> TagScreen.of(stack.getItem()).open(), null, null).open());
        this.tag.setTooltip(Tooltip.create(Component.translatable("kubejsige.tag_item")));
        this.addRenderableWidget(this.tag.at(this.blockTag.getX() - 4 - this.tag.getWidth(), this.top + 7));
        this.addRenderableWidget(new UiButton(Style.QUIET, Icon.SCRIPT, Component.translatable("kubejsige.scripts"), false,
                () -> EditorClient.read("", List.of())).at(right - 84, this.top + 7));
        this.addRenderableWidget(new UiButton(Style.QUIET, Icon.EXPORT, Component.translatable("kubejsige.export_off"), false,
                () -> EditorClient.exportOff(this)).at(right - 62, this.top + 7));
        this.addRenderableWidget(new UiButton(Style.QUIET, Icon.GEAR, Component.translatable("kubejsige.settings"), false,
                () -> new SettingsScreen().open()).at(right - 40, this.top + 7));

        Input search = new Input(Icon.SEARCH, right - main, Component.translatable("kubejsige.search")).at(main, this.top + 32);
        search.setHint(Component.translatable("kubejsige.search_recipes"));
        search.setValue(filter);
        search.setResponder(text -> {
            filter = text;
            this.fill();
            this.cards.scroll.jump(0);
        });
        this.addRenderableWidget(search);

        this.types = this.addRenderableWidget(new Types(this.left + 8, this.top + 32, this.side, bottom - this.top - 32));
        this.cards = this.addRenderableWidget(new Cards(main, this.top + 55, right - main + 4, 10));
        this.apply = new UiButton(Style.MAIN, Icon.RELOAD, Component.translatable("kubejsige.apply"), true, () -> {
            EditorClient.applying = true;
            this.apply.active = false;
            EditorClient.send(Action.RELOAD, Net.NONE, "");
        });
        this.addRenderableWidget(this.apply.at(right - 6 - this.apply.getWidth(), bottom - 21));
        this.refresh();
        this.cards.scroll.jump(cardsAt);
    }

    /** Shows the type that was shown before this one. */
    void back() {
        if (!BEHIND.isEmpty()) {
            AHEAD.push(type);
            this.turnTo(BEHIND.pop());
        }
    }

    /** Takes {@link #back} back, at the end also leaving a recipe. */
    void forward() {
        if (!AHEAD.isEmpty()) {
            BEHIND.push(type);
            this.turnTo(AHEAD.pop());
        } else if (leftRecipe != null) {
            EditorClient.edit(leftRecipe, false);
        }
    }

    private void turnTo(String chosen) {
        type = chosen;
        this.refresh(); // the type may be gone meanwhile
        this.cards.scroll.jump(0);
    }

    /** The list, when the player comes to it from a recipe. */
    static ListScreen from(@Nullable ResourceLocation recipe) {
        AHEAD.clear();
        leftRecipe = recipe;
        return new ListScreen();
    }

    /** A new recipe of the type shown, or first asks which. */
    private void create() {
        if (!type.endsWith(":") && this.canCreate(type)) {
            this.create(type);
            return;
        }
        String mod = Schema.modOf(type);
        List<String> types = this.recipes.keySet().stream().filter(t -> this.canCreate(t) && (mod.isEmpty() || Schema.modOf(t).equals(mod))).toList();
        if (types.size() == 1) {
            this.create(types.getFirst());
            return;
        }
        new ChoiceModal(Component.translatable("kubejsige.choose_type"), types.stream().map(t -> new Choice(Schema.name(t), mod.isEmpty() ? Component.literal(Schema.modName(Schema.modOf(t))) : null, (g, x, y) -> g.renderItem(Schema.icon(t), x, y), () -> false, () -> this.create(t))).toList(), false).open();
    }

    /** Recipes of a type the editor does not know start as a copy of another one. */
    private boolean canCreate(String type) {
        Schema schema = Schema.TYPES.get(type);
        return !type.equals(Drops.TYPE) && (schema != null ? !schema.fields().isEmpty() : Models.types().contains(type) || !type.contains("crafting_special_") && !type.equals(ServerSide.OTHER_SCRIPT) && this.recipes.getOrDefault(type, List.of()).stream().findFirst()
                // one that is disabled is not in the game, and can be copied as well
                .filter(r -> !(this.minecraft.level.getRecipeManager().byKey(r.id()).map(h -> (Object) h.value()).orElse(null) instanceof CustomRecipe)).isPresent());
    }

    private void create(String type) {
        if (Schema.TYPES.containsKey(type)) {
            this.minecraft.setScreen(new EditScreen(null, Schema.fresh(type)));
        } else if (Grid.AVARITIA.containsKey(type)) {
            this.minecraft.setScreen(new EditScreen(null, Grid.fresh(type)));
        } else if (Models.types().contains(type)) {
            Mobs.choose(null, null, mob -> this.minecraft.setScreen(new EditScreen(null, Mobs.fresh(mob))));
        } else {
            EditorClient.edit(this.recipes.get(type).getFirst().id(), true);
        }
    }

    /** What a button of a card does; its name is also the one of its texts. */
    private record Deed(Icon icon, String name, Runnable run) {}

    /** From the right side of the card to the left. */
    private List<Deed> deeds(Shown recipe) {
        List<Deed> deeds = new ArrayList<>();
        if (!isItem(recipe) && !isBlock(recipe)) {
            State state = recipe.state();
            deeds.add(new Deed(state == null ? Icon.OFF : state == State.ADDED && !Drops.is(recipe.id()) ? Icon.TRASH : Icon.UNDO,
                    Drops.is(recipe.id()) ? state == null ? "disable_drop" : "restore_drop" : state == null ? "disable" : state == State.ADDED ? "delete" : "restore", () -> this.change(recipe)));
            if (!Drops.is(recipe.id())) { // each mob has its own
                deeds.add(new Deed(Icon.COPY, "copy", () -> EditorClient.edit(recipe.id(), true)));
            }
            deeds.add(new Deed(Icon.EXPORT, "export", () -> EditorClient.export(recipe.id())));
        }
        if (isItem(recipe) || hasItem(recipe)) {
            boolean hidden = EditorClient.hidden.contains(item(recipe));
            deeds.add(new Deed(hidden ? Icon.EYE : Icon.EYE_OFF, hidden ? "show" : "hide", () -> EditorClient.send(hidden ? Action.SHOW : Action.HIDE, item(recipe), "")));
        }
        if (isItem(recipe) || isBlock(recipe) || hasItem(recipe)) {
            deeds.add(recipe.type().equals(TAGS) || isBlock(recipe) ? 0 : deeds.size(), new Deed(Icon.TAG, "tag", () -> tagsOf(recipe)));
        }
        return deeds;
    }

    /** Of all blocks, as some have no item. */
    private static void pickBlock() {
        new ChoiceModal(Component.translatable("kubejsige.tag_block"), BuiltInRegistries.BLOCK.stream().map(block -> new Choice(block.getName(),
                Component.literal(BuiltInRegistries.BLOCK.getKey(block).toString()), (g, x, y) -> g.renderItem(new ItemStack(block), x, y),
                () -> false, () -> TagScreen.of(block).open())).toList(), false).open();
    }

    private static boolean isBlock(Shown card) {
        return card.type().equals(BLOCK_TAGS);
    }

    /** Whether the game has something else than the script says. */
    private static boolean isClash(Shown card) {
        if (card.state() != null) {
            Net.Row row = EditorClient.changes.get(card.id());
            return row != null && row.clash();
        }
        return (isBlock(card) || card.type().equals(TAGS))
                && EditorClient.tags(isBlock(card)).getOrDefault(card.id(), Map.of()).values().stream().anyMatch(Net.Tag::clash);
    }

    /** Whether the card is of an item, not of a recipe. */
    private static boolean isItem(Shown card) {
        return card.type().equals(HIDDEN) || card.type().equals(TAGS);
    }

    /** All data models share one item, and mobs show their egg, so nothing is done with it from the card of one. */
    private static boolean hasItem(Shown recipe) {
        return !recipe.icon().isEmpty() && !Script.isFile(recipe.id());
    }

    private static void tagsOf(Shown card) {
        (isBlock(card) ? TagScreen.of(BuiltInRegistries.BLOCK.get(card.id())) : TagScreen.of(BuiltInRegistries.ITEM.get(item(card)))).open();
    }

    private static ResourceLocation item(Shown recipe) {
        return isItem(recipe) ? recipe.id() : BuiltInRegistries.ITEM.getKey(recipe.icon().getItem());
    }

    private void open(Shown recipe) {
        if (recipe.type().equals(TAGS) || isBlock(recipe)) {
            tagsOf(recipe);
        } else if (!isItem(recipe)) {
            EditorClient.edit(recipe.id(), false);
        }
    }

    /** Opens the recipe of the item, or asks which one when there are more. */
    void find(ItemStack item) {
        List<Shown> all = this.recipes.values().stream().flatMap(List::stream).filter(r -> this.makes(r, item)).toList();
        // trims of armor and the like make the item changed: they count only for an item changed in the same way
        List<Shown> same = all.stream().filter(r -> Drops.is(r.id()) || !r.icon().is(item.getItem()) || r.icon().isComponentsPatchEmpty()
                || ItemStack.isSameItemSameComponents(r.icon(), item)).toList();
        List<Shown> found = same.isEmpty() ? all : same;
        if (found.isEmpty()) {
            this.fail(Component.translatable("kubejsige.no_recipe", item.getHoverName()));
        } else if (found.size() == 1) {
            this.open(found.getFirst());
        } else {
            new ChoiceModal(Component.translatable("kubejsige.choose_recipe", item.getHoverName()), found.stream().map(r -> new Choice(
                    r.state() == State.DISABLED ? Schema.name(r.type()).copy().withStyle(ChatFormatting.STRIKETHROUGH) : Schema.name(r.type()),
                    Component.literal(r.id().toString()), (g, x, y) -> g.renderItem(Schema.icon(r.type()), x, y), () -> false,
                    () -> this.open(r))).toList(), false) {
                @Override
                protected int column() {
                    return 400; // the names of the recipes are long, and they are all that tells them apart
                }
            }.open();
        }
    }

    /** Many mods do not tell the game what a recipe makes; then it is looked for in what the recipe writes. */
    private boolean makes(Shown recipe, ItemStack item) {
        if (Models.is(recipe.id())) {
            JsonObject json = EditorClient.models.get(recipe.id());
            return Models.isOf(recipe.icon(), item) || json != null && Shape.makes(json, item.getItem());
        } else if (Drops.is(recipe.id())) { // the egg opens what the mob drops
            return recipe.icon().is(item.getItem()) && item.getItem() instanceof SpawnEggItem;
        }
        // shortcut: of a recipe that tells only its first product the others are not found, read all recipes when it matters
        var holder = this.minecraft.level.getRecipeManager().byKey(recipe.id());
        if (holder.isEmpty() || this.makesItem(recipe.id())) {
            return recipe.icon().is(item.getItem());
        }
        try {
            return Shape.makes(ServerSide.encode(this.minecraft.level.registryAccess(), holder.get().value()), item.getItem());
        } catch (RuntimeException e) {
            return false; // it cannot be written, so it cannot be edited either
        }
    }

    /** The icon of a recipe that makes no item is one of its ingredients. */
    private boolean makesItem(ResourceLocation id) {
        return this.minecraft.level.getRecipeManager().byKey(id).filter(r -> !r.value().getResultItem(this.minecraft.level.registryAccess()).isEmpty()).isPresent();
    }

    /** Takes back what is in the script, or else disables the recipe. */
    private void change(Shown recipe) {
        boolean drops = Drops.is(recipe.id());
        if (drops && recipe.state() == null && EditorClient.drops.getOrDefault(recipe.id(), List.of()).isEmpty()) {
            this.done(Component.translatable("kubejsige.drops_nothing"));
        } else if (recipe.state() == null) {
            EditorClient.send(Action.DISABLE, recipe.id(), "");
            boolean hides = Backdrop.HIDE_WITH_RECIPE.get();
            if (hides && this.makesItem(recipe.id())) {
                EditorClient.send(Action.HIDE, item(recipe), "");
            } else if (hides && !Drops.is(recipe.id())) { // about a quarter of the recipes of a large pack, as those that make a fluid
                this.done(Component.translatable("kubejsige.not_hidden_note"));
                return;
            }
            if (Backdrop.SKIP_DISABLED.get() && !type.equals(CHANGED)) {
                this.done(Component.translatable("kubejsige.disabled_note"));
            }
        } else if (recipe.state() == State.DISABLED) {
            EditorClient.send(Action.RESTORE, recipe.id(), "");
            if (Backdrop.HIDE_WITH_RECIPE.get() && hasItem(recipe) && EditorClient.hidden.contains(item(recipe))) {
                EditorClient.send(Action.SHOW, item(recipe), "");
            }
        } else { // what was made is lost
            boolean added = recipe.state() == State.ADDED;
            new ConfirmModal(Component.translatable(drops ? "kubejsige.restore_drop_ask" : added ? "kubejsige.delete_ask" : "kubejsige.restore_ask"),
                    Component.translatable(drops ? "kubejsige.restore_drop_text" : added ? "kubejsige.delete_text" : "kubejsige.restore_text", drops ? recipe.icon().getHoverName() : recipe.id().toString()),
                    Component.translatable(added && !drops ? "kubejsige.delete" : "kubejsige.restore"), () -> EditorClient.send(Action.RESTORE, recipe.id(), "")).open();
        }
    }

    // ------------------------------------------------------------------ what is shown

    /** Reads the recipes of the game and what the script changes in them. */
    void refresh() {
        Map<String, Map<ResourceLocation, Shown>> found = new TreeMap<>();
        for (RecipeHolder<?> holder : this.minecraft.level.getRecipeManager().getRecipes()) {
            ResourceLocation type = BuiltInRegistries.RECIPE_SERIALIZER.getKey(holder.value().getSerializer());
            if (type != null) {
                ItemStack icon = ServerSide.icon(holder.value(), this.minecraft.level.registryAccess());
                if (!icon.isEmpty()) {
                    Schema.ICONS.computeIfAbsent(type.toString(), t -> Schema.findIcon(t, holder.value(), icon));
                }
                found.computeIfAbsent(type.toString(), t -> new TreeMap<>()).put(holder.id(), new Shown(holder.id(), type.toString(), icon, null));
            }
        }
        for (String type : Models.types()) { // also when there is none of it
            Schema.ICONS.putIfAbsent(type, Ui.stack("hostilenetworks:loot_fabricator"));
            found.put(type, new TreeMap<>());
        }
        EditorClient.models.forEach((id, json) -> {
            String type = json.get("type").getAsString();
            found.computeIfAbsent(type, t -> new TreeMap<>()).put(id, new Shown(id, type, Models.icon(id, json, this.minecraft.level.registryAccess()), null));
        });
        EditorClient.drops.keySet().forEach(id -> found.computeIfAbsent(Drops.TYPE, t -> new TreeMap<>()).put(id, new Shown(id, Drops.TYPE, Drops.icon(id), null)));
        for (Net.Row row : EditorClient.changes.values()) {
            found.values().forEach(rows -> rows.remove(row.id())); // the type can have changed too
            found.computeIfAbsent(row.type(), t -> new TreeMap<>()).put(row.id(), new Shown(row.id(), row.type(), row.icon(), row.state()));
        }
        Schema.TYPES.keySet().forEach(type -> found.computeIfAbsent(type, t -> new TreeMap<>()));
        Map<String, String> names = new HashMap<>();
        this.recipes = new LinkedHashMap<>();
        found.keySet().stream().sorted(Comparator.comparing((String t) -> !Schema.modOf(t).equals("minecraft"))
                .thenComparing(t -> names.computeIfAbsent(Schema.modOf(t), Schema::modName), String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(t -> !Schema.TYPES.containsKey(t)).thenComparing(t -> Schema.name(t).getString()))
                .forEach(t -> this.recipes.put(t, List.copyOf(found.get(t).values())));
        if (!type.equals(ALL) && !type.equals(CHANGED) && !type.equals(HIDDEN) && !type.equals(TAGS) && !type.endsWith(":") && !this.recipes.containsKey(type)) {
            type = ALL;
        }
        this.fill();
        boolean pending = EditorClient.pending || EditorClient.applying;
        this.apply.visible = pending;
        this.apply.active = !EditorClient.applying;
        int bottom = this.top + this.panelHeight - 8 - (pending ? 30 : 0);
        this.cards.setHeight(bottom - this.cards.getY());
        this.cards.scroll.area(this.cards.getX(), this.cards.getY(), this.cards.getWidth(), this.cards.getHeight());
    }

    /** The names of what the mob drops. */
    private static String drops(ResourceLocation mob) {
        List<String> items = EditorClient.drops.getOrDefault(mob, List.of());
        return items.isEmpty() ? Component.translatable("kubejsige.no_drops").getString() : items.stream().map(name -> Optional.ofNullable(ResourceLocation.tryParse(name))
                .flatMap(BuiltInRegistries.ITEM::getOptional).map(item -> item.getDescription().getString()).orElseGet(() -> Drops.name(name))).collect(Collectors.joining(", "));
    }

    /** All the words; one with @ is the start of a mod. */
    private static boolean fits(Shown recipe) {
        String text = filter.toLowerCase(Locale.ROOT).trim();
        if (text.isEmpty()) {
            return true;
        }
        String all = (recipe.id() + " " + recipe.icon().getHoverName().getString() + " " + (Drops.is(recipe.id()) ? drops(recipe.id()) : "")).toLowerCase(Locale.ROOT);
        for (String word : text.split("\\s+")) {
            if (word.startsWith("@") ? !recipe.id().getNamespace().startsWith(word.substring(1)) && !recipe.type().startsWith(word.substring(1)) : !all.contains(word)) {
                return false;
            }
        }
        return true;
    }

    private static <T extends ItemLike> List<Shown> items(Collection<ResourceLocation> ids, String type, Registry<T> kind) {
        return ids.stream().sorted(Comparator.comparing(ResourceLocation::getNamespace).thenComparing(ResourceLocation::getPath))
                .map(id -> new Shown(id, type, kind.getOptional(id).map(ItemStack::new).orElse(ItemStack.EMPTY), null))
                .filter(ListScreen::fits).toList();
    }

    private void fill() {
        List<Shown> fit = this.recipes.values().stream().flatMap(List::stream).filter(ListScreen::fits).toList();
        Map<Boolean, List<Shown>> all = fit.stream().filter(r -> !Backdrop.SKIP_DISABLED.get() || r.state() != State.DISABLED).collect(Collectors.partitioningBy(r -> Drops.is(r.id())));
        List<Shown> seen = all.get(false);
        List<Shown> mobs = all.get(true);
        this.total = this.recipes.values().stream().mapToInt(List::size).sum() - this.recipes.getOrDefault(Drops.TYPE, List.of()).size();
        this.rows.clear();
        this.rows.add(new Row(ALL, Component.translatable("kubejsige.all_recipes"), Ui.stack("minecraft:knowledge_book"), seen.size()));
        this.rows.add(new Row(CHANGED, Component.translatable("kubejsige.changed"), Ui.stack("minecraft:writable_book"), (int) fit.stream().filter(r -> r.state() != null).count()));
        List<Shown> hidden = items(EditorClient.hidden, HIDDEN, BuiltInRegistries.ITEM);
        List<Shown> tagged = Stream.concat(items(EditorClient.tags(false).keySet(), TAGS, BuiltInRegistries.ITEM).stream(),
                items(EditorClient.tags(true).keySet(), BLOCK_TAGS, BuiltInRegistries.BLOCK).stream()).toList();
        this.rows.add(new Row(HIDDEN, Component.translatable("kubejsige.hidden"), Ui.stack("minecraft:ender_eye"), hidden.size()));
        this.rows.add(new Row(TAGS, Component.translatable("kubejsige.changed_tags"), Ui.stack("minecraft:name_tag"), tagged.size()));
        this.rows.add(new Row(Drops.TYPE, Schema.name(Drops.TYPE), Ui.stack("minecraft:bone"), mobs.size()));
        boolean models = Models.types().stream().anyMatch(t -> type.equals(t) || type.equals(Schema.modOf(t) + ":"));
        this.create.setMessage(Component.translatable(models ? "kubejsige.create_model" : "kubejsige.create"));
        this.create.visible = !type.equals(HIDDEN) && !type.equals(TAGS) && !type.equals(Drops.TYPE);
        this.tag.visible = type.equals(TAGS);
        this.blockTag.visible = this.tag.visible;
        this.hide.visible = type.equals(HIDDEN);
        Map<String, Integer> counts = new HashMap<>();
        seen.forEach(r -> {
            counts.merge(r.type(), 1, Integer::sum);
            counts.merge(Schema.modOf(r.type()) + ":", 1, Integer::sum);
        });
        String open = Schema.modOf(type);
        String last = "";
        for (String name : this.recipes.keySet()) { // only the types of the chosen mod are shown
            if (name.equals(Drops.TYPE)) {
                continue;
            }
            String mod = Schema.modOf(name);
            if (!mod.equals(last) && (counts.containsKey(mod + ":") || mod.equals(open) || filter.isBlank())) {
                this.rows.add(new Row(mod + ":", Component.literal(Schema.modName(mod)), ItemStack.EMPTY, counts.getOrDefault(mod + ":", 0)));
            }
            last = mod;
            if (mod.equals(open) && (counts.containsKey(name) || name.equals(type) || filter.isBlank())) {
                this.rows.add(new Row(name, Schema.name(name), Schema.icon(name), counts.getOrDefault(name, 0)));
            }
        }
        this.shown = type.equals(HIDDEN) ? hidden : type.equals(TAGS) ? tagged : (type.equals(CHANGED) ? fit : type.equals(Drops.TYPE) ? mobs : seen).stream().filter(r -> type.equals(ALL) || (type.equals(CHANGED) ? r.state() != null : type.endsWith(":") ? r.type().startsWith(type) : r.type().equals(type)))
                .sorted(Comparator.comparing((Shown r) -> r.state() == null)).toList();
    }

    // ------------------------------------------------------------------ drawing

    @Override
    protected int noteBottom() {
        return super.noteBottom() - (this.apply.visible ? 28 : 0);
    }

    @Override
    protected void drawPanel(GuiGraphics g, int mouseX, int mouseY) {
        g.renderItem(Ui.stack("minecraft:knowledge_book"), this.left + 10, this.top + 7);
        int room = Stream.of(this.create, this.hide, this.tag).filter(b -> b.visible).mapToInt(UiButton::getX).min().orElse(this.left + this.panelWidth - 96) - this.left - 38;
        Ui.text(g, this.title, this.left + 32, this.top + 7, room, Ui.TEXT);
        Ui.text(g, Component.translatable("kubejsige.counts", this.total, EditorClient.changes.size()), this.left + 32, this.top + 17, room, Ui.MUTED);
        if (this.apply.visible) {
            int x = this.cards.getX();
            int y = this.top + this.panelHeight - 32;
            int width = this.panelWidth - this.side - 22;
            Ui.box(g, x, y, width, 24, 6, Ui.mix(Ui.PANEL, Ui.GOLD, 0.1F), Ui.mix(Ui.PANEL, Ui.GOLD, 0.45F));
            Ui.icon(g, Icon.RELOAD, x + 7, y + 7, 10, Ui.GOLD);
            Ui.text(g, Component.translatable(EditorClient.applying ? "kubejsige.applying" : "kubejsige.pending"), x + 22, y + 8, width - 36 - this.apply.getWidth(), Ui.TEXT);
        }
    }

    @Override
    protected void drawOver(GuiGraphics g, int mouseX, int mouseY, float partial) {
        cardsAt = this.cards.scroll.target();
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (key == InputConstants.KEY_DOWN && this.getFocused() instanceof Input) {
            this.setFocused(this.cards);
            this.cards.move(0);
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    /** The mods, and the types of the one that is open. */
    private final class Types extends Pane {
        private static final int ROW = 18;

        private Types(int x, int y, int w, int h) {
            super(x, y, w, h, Component.translatable("kubejsige.types"));
        }

        private static boolean isMod(Row row) {
            return row.type().endsWith(":");
        }

        @Nullable
        private Row at(double x, double y) {
            return x < 0 || y < 0 || y >= ListScreen.this.rows.size() * ROW ? null : ListScreen.this.rows.get((int) (y / ROW));
        }

        @Override
        protected void draw(GuiGraphics g, int top, int mouseX, int mouseY) {
            this.scroll.content(ListScreen.this.rows.size() * ROW);
            Row hot = this.at(mouseX - this.getX(), mouseY - top);
            int y = top;
            int width = this.scroll.room();
            for (Row row : ListScreen.this.rows) {
                if (y + ROW > this.getY() && y < this.getY() + this.height) {
                    boolean on = row.type().equals(type);
                    boolean open = isMod(row) && type.startsWith(row.type());
                    if (on || row == hot) {
                        Ui.round(g, this.getX(), y, width, ROW - 1, 5, on ? Ui.tone(0xFF3A2F58) : Ui.CARD);
                    }
                    if (on) {
                        Ui.round(g, this.getX(), y + 4, 2, ROW - 9, 1, Ui.ACCENT);
                    }
                    int indent = row.type().indexOf(':') > 0 && !isMod(row) && !row.type().equals(Drops.TYPE) ? 27 : 23;
                    if (isMod(row)) {
                        Ui.icon(g, open ? Icon.DOWN : Icon.ARROW, this.getX() + 8, y + 4, 9, open ? Ui.ACCENT : Ui.tone(0xFF7A7193));
                    } else {
                        Ui.item(g, row.icon(), this.getX() + indent - 18, y + 2, 0.8125F);
                    }
                    Component count = Component.literal(String.valueOf(row.count()));
                    int right = this.getX() + width - 5 - ListScreen.this.font.width(count);
                    boolean some = row.count() > 0;
                    Ui.text(g, count, right, y + 5, 40, List.of(CHANGED, HIDDEN, TAGS).contains(row.type()) && some ? Ui.GOLD : Ui.tone(0xFF7A7193));
                    int room = right - this.getX() - indent - 4;
                    Ui.text(g, row.name(), this.getX() + indent, y + 5, room, on || open ? Ui.TEXT : some ? Ui.tone(0xFFCFC8DF) : Ui.tone(0xFF7A7193));
                    if (row == hot && ListScreen.this.font.width(row.name()) > room) {
                        Ui.tooltip(row.name());
                    }
                }
                y += ROW;
            }
        }

        @Override
        protected boolean press(double x, double y, int button) {
            Row row = this.at(x, y);
            if (row == null) {
                return false;
            }
            this.choose(row.type().equals(type) && isMod(row) ? ALL : row.type());
            return true;
        }

        private void choose(String chosen) {
            if (!chosen.equals(type)) {
                BEHIND.push(type);
                AHEAD.clear();
                leftRecipe = null;
            }
            type = chosen;
            ListScreen.this.fill();
            ListScreen.this.cards.scroll.jump(0);
        }

        @Override
        public boolean keyPressed(int key, int scan, int modifiers) {
            int by = key == InputConstants.KEY_DOWN ? 1 : key == InputConstants.KEY_UP ? -1 : 0;
            if (by == 0) {
                return false;
            }
            List<String> all = ListScreen.this.rows.stream().map(Row::type).toList();
            this.choose(all.get(Math.clamp(all.indexOf(type) + by, 0, all.size() - 1)));
            return true;
        }
    }

    private final class Cards extends Pane {
        private static final int ROW = 32;

        private Cards(int x, int y, int w, int h) {
            super(x, y, w, h, Component.translatable("kubejsige.all_recipes"));
        }

        private int columns() {
            return Math.max(1, this.scroll.room() / 170);
        }

        private int cell() {
            return this.scroll.room() / this.columns();
        }

        private int at(double x, double y) {
            int column = (int) (x / this.cell());
            int index = (int) (y / ROW) * this.columns() + column;
            return x < 0 || y < 0 || column >= this.columns() || index >= ListScreen.this.shown.size() ? -1 : index;
        }

        /** Which of the {@link #deeds} the mouse is on, or -1. */
        private int button(Shown recipe, double x, double y) {
            double fromRight = (this.columns() * this.cell() - x) % this.cell() - 9;
            double down = y % ROW;
            return down < 6 || down >= 22 || fromRight < 0 || fromRight >= 18 * ListScreen.this.deeds(recipe).size() ? -1 : (int) (fromRight / 18);
        }

        @Override
        protected void draw(GuiGraphics g, int top, int mouseX, int mouseY) {
            List<Shown> shown = ListScreen.this.shown;
            this.scroll.content((shown.size() + this.columns() - 1) / this.columns() * ROW);
            int hot = this.at(mouseX - this.getX(), mouseY - top);
            int width = this.cell() - 5;
            for (int i = 0; i < shown.size(); i++) {
                int x = this.getX() + i % this.columns() * this.cell();
                int y = top + i / this.columns() * ROW;
                if (y + ROW >= this.getY() && y <= this.getY() + this.height) {
                    Shown recipe = shown.get(i);
                    boolean on = i == hot || this.isFocused() && recipe.id().equals(chosen);
                    this.card(g, recipe, x, y, width, on, i == hot ? this.button(recipe, mouseX - this.getX(), mouseY - top) : -1);
                }
            }
            if (shown.isEmpty()) {
                int y = this.getY() + this.height / 2;
                Ui.icon(g, Icon.SEARCH, this.getX() + this.width / 2 - 10, y - 24, 20, Ui.tone(0xFF5A5074));
                Ui.centered(g, Component.translatable(!filter.isBlank() ? "kubejsige.nothing" : type.equals(CHANGED) ? "kubejsige.no_changes"
                        : type.equals(HIDDEN) ? "kubejsige.no_hidden" : type.equals(TAGS) ? "kubejsige.no_changed_tags" : "kubejsige.nothing"), this.getX() + this.width / 2, y + 2, this.width - 10, Ui.MUTED);
            }
        }

        private void card(GuiGraphics g, Shown recipe, int x, int y, int width, boolean on, int button) {
            State state = recipe.state();
            int color = state == null ? 0 : state == State.ADDED ? Ui.GREEN : state == State.EDITED ? Ui.GOLD : Ui.RED;
            Ui.box(g, x, y, width, ROW - 4, 6, on ? Ui.RAISED : Ui.CARD, on ? Ui.ACCENT : state == null ? Ui.LINE : Ui.mix(Ui.LINE, color, 0.5F));
            ItemStack icon = recipe.icon().isEmpty() && !isBlock(recipe) ? Schema.icon(recipe.type()) : recipe.icon();
            g.renderItem(icon, x + 7, y + 6);
            int right = x + width - 4;
            if (isClash(recipe)) {
                Ui.icon(g, Icon.WARN, right - 14, y + 9, 10, Ui.GOLD);
                right -= 16;
            }
            if (on) {
                List<Deed> deeds = ListScreen.this.deeds(recipe);
                for (int i = 0; i < deeds.size(); i++) {
                    this.action(g, deeds.get(i), recipe, right - 18 * (i + 1), y + 6, button == i);
                }
                right -= 18 * deeds.size() + 2;
            } else {
                if (state != null) {
                    right -= 3 + Ui.pill(g, Component.translatable("kubejsige.state." + state.name().toLowerCase(Locale.ROOT)), right - 2, y + 8, color);
                }
                if (isBlock(recipe)) {
                    right -= 3 + Ui.pill(g, Component.translatable("kubejsige.block"), right - 2, y + 8, Ui.MUTED);
                }
                if (!recipe.type().equals(HIDDEN) && !recipe.icon().isEmpty() && EditorClient.hidden.contains(item(recipe))) {
                    Ui.icon(g, Icon.EYE_OFF, right - 14, y + 9, 10, Ui.MUTED);
                    right -= 16;
                }
            }
            Component name = isBlock(recipe) ? BuiltInRegistries.BLOCK.get(recipe.id()).getName() : recipe.icon().isEmpty() ? Component.literal(recipe.id().getPath()) : recipe.icon().getHoverName();
            if (state == State.DISABLED) {
                name = name.copy().withStyle(ChatFormatting.STRIKETHROUGH);
            }
            int room = right - x - 32;
            Ui.text(g, name, x + 29, y + 5, room, state == State.DISABLED ? Ui.MUTED : Ui.TEXT);
            Ui.text(g, Component.literal(Drops.is(recipe.id()) ? drops(recipe.id()) : recipe.id().toString()), x + 29, y + 15, room, Ui.tone(0xFF7F769A));
            boolean cut = Math.max(ListScreen.this.font.width(name), ListScreen.this.font.width(recipe.id().toString())) > width - 36; // the buttons stay in sight
            if (on && cut && button < 0 && this.isHovered()) {
                Ui.tooltip(name, Component.literal(recipe.id().toString()).withStyle(ChatFormatting.GRAY));
            }
        }

        private void action(GuiGraphics g, Deed deed, Shown recipe, int x, int y, boolean on) {
            if (on) {
                Ui.round(g, x, y, 16, 16, 4, Ui.tone(0xFF4B3F6B));
                Ui.tooltip(Component.translatable("kubejsige." + deed.name()), Component.translatable("kubejsige." + deed.name() + "_help", recipe.icon().getHoverName()).withStyle(ChatFormatting.GRAY));
            }
            Ui.icon(g, deed.icon(), x + 3, y + 3, 10, on ? Ui.TEXT : Ui.MUTED);
        }

        @Override
        protected boolean press(double x, double y, int button) {
            int index = this.at(x, y);
            if (index < 0 || button != 0) {
                return false;
            }
            Shown recipe = ListScreen.this.shown.get(index);
            chosen = recipe.id();
            int deed = this.button(recipe, x, y);
            if (deed < 0) {
                ListScreen.this.open(recipe);
            } else {
                ListScreen.this.deeds(recipe).get(deed).run().run();
            }
            return true;
        }

        private void move(int by) {
            List<Shown> shown = ListScreen.this.shown;
            if (!shown.isEmpty()) {
                int now = shown.stream().map(Shown::id).toList().indexOf(chosen);
                int next = now < 0 ? 0 : Math.clamp(now + by, 0, shown.size() - 1);
                chosen = shown.get(next).id();
                this.scroll.show(next / this.columns() * ROW, ROW);
            }
        }

        @Override
        public boolean keyPressed(int key, int scan, int modifiers) {
            Shown now = ListScreen.this.shown.stream().filter(r -> r.id().equals(chosen)).findFirst().orElse(null);
            switch (key) {
                case InputConstants.KEY_DOWN -> this.move(this.columns());
                case InputConstants.KEY_UP -> this.move(-this.columns());
                case InputConstants.KEY_LEFT -> this.move(-1);
                case InputConstants.KEY_RIGHT -> this.move(1);
                case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> {
                    if (now != null) {
                        ListScreen.this.open(now);
                    }
                }
                case InputConstants.KEY_DELETE -> {
                    if (now != null) {
                        ListScreen.this.deeds(now).getFirst().run().run();
                    }
                }
                default -> {
                    return false;
                }
            }
            return true;
        }
    }
}
