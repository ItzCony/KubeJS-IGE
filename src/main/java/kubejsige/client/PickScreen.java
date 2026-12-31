package kubejsige.client;

import com.google.gson.JsonElement;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.navigation.CommonInputs;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.Nullable;
import kubejsige.client.Ui.Icon;
import kubejsige.client.UiButton.Style;

/** Chooses an item, or a tag: by the switch, or when the search begins with #. */
final class PickScreen extends Modal {
    private static final int CELL = 20;
    private static final int TAG_ROW = 22;

    /** @param tag its name with #, null for an item */
    private record Entry(ItemStack stack, @Nullable String tag, int size, String words) {}

    private static final List<Entry> RECENT = new ArrayList<>();
    private static String last = "";
    private static boolean lastTags;

    @Nullable private final BiConsumer<ItemStack, Boolean> item;
    @Nullable private final BiConsumer<JsonElement, Boolean> tag;
    @Nullable private final Runnable clear;
    private final List<Entry> items = new ArrayList<>();
    private final List<Entry> tags = new ArrayList<>();
    private List<Entry> found = List.of();
    /** What the tags are of. */
    private Registry<? extends ItemLike> kind = BuiltInRegistries.ITEM;
    private boolean showTags;
    /** Adds to what the slot has, as shift does. */
    private boolean add;
    @Nullable private Entry hot;
    private Input search;
    private Segments kinds;
    private Found list;

    /**
     * @param item null for the name of a tag, which may also be a new one
     * @param tag null where only an item can stand. The flags say to add to what is in the slot.
     * @param clear null when there is nothing in the slot
     */
    PickScreen(Component title, @Nullable BiConsumer<ItemStack, Boolean> item, @Nullable BiConsumer<JsonElement, Boolean> tag, @Nullable Runnable clear) {
        super(title);
        this.item = item;
        this.tag = tag;
        this.clear = clear;
        this.showTags = item == null || tag != null && lastTags;
    }

    /** Only the names of tags, also new ones. */
    PickScreen(Component title, boolean ofBlocks, Consumer<ResourceLocation> tag) {
        this(title, null, (json, more) -> tag.accept(ResourceLocation.parse(json.getAsJsonObject().get("tag").getAsString())), null);
        this.kind = ofBlocks ? BuiltInRegistries.BLOCK : BuiltInRegistries.ITEM;
    }

    private <T extends ItemLike> void addTags(Registry<T> kind) {
        kind.getTags().filter(pair -> pair.getSecond().size() > 0).forEach(pair -> this.tags.add(new Entry(
                pair.getSecond().stream().map(h -> new ItemStack(h.value())).filter(stack -> !stack.isEmpty()).findFirst().orElse(ItemStack.EMPTY),
                "#" + pair.getFirst().location(), pair.getSecond().size(), "#" + pair.getFirst().location())));
    }

    private static <T extends ItemLike> List<Component> names(Registry<T> kind, ResourceLocation tag) {
        return StreamSupport.stream(kind.getTagOrEmpty(TagKey.create(kind.key(), tag)).spliterator(), false)
                .map(h -> h.value() instanceof Block block ? block.getName() : new ItemStack(h.value()).getHoverName()).toList();
    }

    @Override
    protected void init() {
        if (this.items.isEmpty()) {
            CreativeModeTabs.tryRebuildTabContents(this.minecraft.level.enabledFeatures(), true, this.minecraft.level.registryAccess());
            for (ItemStack stack : CreativeModeTabs.searchTab().getDisplayItems()) {
                this.items.add(new Entry(stack, null, 1, (stack.getHoverName().getString() + " " + BuiltInRegistries.ITEM.getKey(stack.getItem())).toLowerCase(Locale.ROOT)));
            }
            this.addTags(this.kind);
            this.tags.sort(Comparator.comparing(Entry::tag));
        }
        this.middle(400, 320);
        int x = this.left + 10;
        int y = this.top + HEAD;
        int right = this.left + this.panelWidth - 10;
        this.kinds = new Segments(List.of(Component.translatable("kubejsige.items"), Component.translatable("kubejsige.tags")), this.showTags ? 1 : 0, chosen -> {
            this.showTags = chosen == 1;
            if (!this.showTags && this.search.getValue().startsWith("#")) {
                this.search.setValue(this.search.getValue().substring(1));
            }
            this.find();
        });
        int room = right - x;
        if (this.tag != null && this.item != null) {
            this.addRenderableWidget(this.kinds.at(right - this.kinds.getWidth(), y));
            room -= this.kinds.getWidth() + 6;
        }
        this.search = new Input(Icon.SEARCH, room, Component.translatable("kubejsige.search")).at(x, y);
        this.search.setHint(Component.translatable(this.item == null ? "kubejsige.search_tag" : "kubejsige.search"));
        this.search.setValue(this.item == null ? "" : last);
        this.search.setResponder(text -> {
            if (this.item != null) {
                last = text;
            }
            if (this.tag != null && text.startsWith("#") && !this.showTags) {
                this.showTags = true;
                this.kinds.show(1);
            }
            this.find();
        });
        this.addRenderableWidget(this.search);
        this.setInitialFocus(this.search);
        this.search.moveCursorToEnd(false);
        this.search.setHighlightPos(0); // typing replaces the last search
        int bottom = this.top + this.panelHeight - 24;
        if (this.clear != null) {
            UiButton empty = new UiButton(Style.QUIET, Icon.TRASH, Component.translatable("kubejsige.clear"), true, () -> {
                this.onClose(); // the screen of the slot has to be there again before the slot changes
                this.clear.run();
            });
            this.addRenderableWidget(empty.at(right - empty.getWidth(), bottom + 1));
            if (this.tag != null) {
                Component label = Component.translatable("kubejsige.add_more");
                int width = this.font.width(label) + 27;
                Toggle more = new Toggle(width, label, this.add, on -> this.add = on);
                more.setPosition(right - empty.getWidth() - width - 6, bottom + 1);
                more.setTooltip(Tooltip.create(Component.translatable("kubejsige.add_more_help")));
                this.addRenderableWidget(more);
            }
        }
        this.list = this.addRenderableWidget(new Found(x, y + 24, this.panelWidth - 16, bottom - y - 27));
        this.find();
    }

    private void find() {
        String text = this.search.getValue().toLowerCase(Locale.ROOT).trim();
        String[] words = (text.startsWith("#") ? text.substring(1) : text).split(" +");
        this.found = (this.showTags ? this.tags : this.items).stream().filter(e -> Arrays.stream(words).allMatch(e.words()::contains)).toList();
        ResourceLocation fresh = this.item == null && words[0].indexOf(':') > 0 && !words[0].endsWith(":") ? ResourceLocation.tryParse(words[0]) : null;
        if (fresh != null && this.tags.stream().noneMatch(e -> e.words().equals("#" + fresh))) {
            this.found = Stream.concat(Stream.of(new Entry(Ui.stack("minecraft:name_tag"), "#" + fresh, 0, "#" + fresh)), this.found.stream()).toList();
        }
        if (this.list != null) {
            this.list.scroll.jump(0);
        }
    }

    private void take(Entry entry) {
        boolean more = this.add || hasShiftDown();
        if (this.item != null) {
            lastTags = entry.tag() != null;
            RECENT.removeIf(e -> e.words().equals(entry.words()) && ItemStack.isSameItemSameComponents(e.stack(), entry.stack()));
            RECENT.addFirst(entry);
        }
        this.onClose();
        if (entry.tag() == null) {
            this.item.accept(entry.stack(), more);
        } else {
            this.tag.accept(Json.tag(ResourceLocation.parse(entry.tag().substring(1))), more);
        }
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (CommonInputs.selected(key) && this.getFocused() == this.search && !this.found.isEmpty() && key != InputConstants.KEY_SPACE) {
            this.take(this.found.getFirst());
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override
    protected void drawOver(GuiGraphics g, int mouseX, int mouseY, float partial) {
        int y = this.top + this.panelHeight - 18;
        int room = this.panelWidth - 20 - (this.clear == null ? 0 : this.tag == null ? 80 : 190);
        if (this.hot != null && this.hot.tag() == null) {
            Ui.text(g, this.hot.stack().getHoverName().copy().append(Component.literal("  " + BuiltInRegistries.ITEM.getKey(this.hot.stack().getItem())).withColor(Ui.MUTED)),
                    this.left + 10, y, room, Ui.TEXT);
        } else if (this.hot == null) {
            Ui.text(g, Component.translatable(this.showTags ? "kubejsige.found_tags" : "kubejsige.found_items", this.found.size()), this.left + 10, y, room, Ui.MUTED);
        }
        this.hot = null;
    }

    private final class Found extends Pane {
        private Found(int x, int y, int w, int h) {
            super(x, y, w, h, PickScreen.this.title);
        }

        /** The last ones chosen, in a row of their own. */
        private List<Entry> recent() {
            PickScreen pick = PickScreen.this;
            return pick.showTags || !pick.search.getValue().isBlank() ? List.of()
                    : RECENT.stream().filter(e -> e.tag() == null || pick.tag != null).limit(this.columns()).toList();
        }

        private int columns() {
            return PickScreen.this.showTags ? Math.max(1, this.scroll.room() / 185) : this.scroll.room() / CELL;
        }

        private int row() {
            return PickScreen.this.showTags ? TAG_ROW : CELL;
        }

        private int cell() {
            return PickScreen.this.showTags ? this.scroll.room() / this.columns() : CELL;
        }

        private int head() {
            return this.recent().isEmpty() ? 0 : CELL + 26;
        }

        @Nullable
        private Entry at(double x, double y) {
            if (x < 0 || y < 0 || x >= this.columns() * this.cell()) {
                return null;
            }
            List<Entry> recent = this.recent();
            if (y < this.head()) {
                int index = (int) (x / CELL);
                return y >= 12 && y < 12 + CELL && index < recent.size() ? recent.get(index) : null;
            }
            int index = (int) ((y - this.head()) / this.row()) * this.columns() + (int) (x / this.cell());
            return index < PickScreen.this.found.size() ? PickScreen.this.found.get(index) : null;
        }

        private void cell(GuiGraphics g, Entry entry, int x, int y, boolean hot) {
            if (hot) {
                Ui.box(g, x, y, CELL, CELL, 4, Ui.tone(0xFF453A62), Ui.ACCENT);
            }
            g.renderItem(entry.stack(), x + 2, y + 2);
            if (entry.tag() != null) {
                g.pose().pushPose();
                g.pose().translate(0.0F, 0.0F, 200.0F);
                g.drawString(PickScreen.this.font, "#", x + 1, y + 1, Ui.GOLD, true);
                g.pose().popPose();
            }
        }

        @Override
        protected void draw(GuiGraphics g, int top, int mouseX, int mouseY) {
            PickScreen pick = PickScreen.this;
            int columns = this.columns();
            this.scroll.content(this.head() + (pick.found.size() + columns - 1) / columns * this.row());
            Entry hot = this.at(mouseX - this.getX(), mouseY - top);
            pick.hot = hot;
            List<Entry> recent = this.recent();
            if (!recent.isEmpty()) {
                Ui.text(g, Component.translatable("kubejsige.recent"), this.getX() + 1, top + 1, Ui.MUTED);
                for (int i = 0; i < recent.size(); i++) {
                    this.cell(g, recent.get(i), this.getX() + i * CELL, top + 12, hot == recent.get(i) && mouseY < top + this.head());
                }
                Ui.text(g, Component.translatable("kubejsige.all_items"), this.getX() + 1, top + CELL + 16, Ui.MUTED);
            }
            int first = Math.max(0, (this.getY() - top - this.head()) / this.row()) * columns;
            int end = Math.min(pick.found.size(), first + (this.height / this.row() + 2) * columns);
            for (int i = first; i < end; i++) {
                Entry entry = pick.found.get(i);
                int x = this.getX() + i % columns * this.cell();
                int y = top + this.head() + i / columns * this.row();
                boolean over = entry == hot && mouseY >= top + this.head();
                if (!pick.showTags) {
                    this.cell(g, entry, x, y, over);
                    continue;
                }
                int width = this.cell() - 4;
                Ui.box(g, x, y, width, TAG_ROW - 3, 5, over ? Ui.RAISED : Ui.CARD, over ? Ui.ACCENT : Ui.LINE);
                g.renderItem(entry.stack(), x + 3, y + 1);
                int pill = Ui.pill(g, entry.size() == 0 ? Component.translatable("kubejsige.new_tag") : Component.literal(String.valueOf(entry.size())), x + width - 4, y + 4, Ui.MUTED);
                Ui.text(g, Component.literal(entry.tag()), x + 23, y + 6, width - 32 - pill, Ui.TEXT);
            }
            if (pick.found.isEmpty()) {
                Ui.centered(g, Component.translatable("kubejsige.nothing"), this.getX() + this.width / 2, this.getY() + this.height / 2 - 4, this.width - 10, Ui.MUTED);
            }
            if (hot != null && hot.tag() != null) {
                List<Component> lines = new ArrayList<>(List.of(Component.literal(hot.tag())));
                var all = names(PickScreen.this.kind, ResourceLocation.parse(hot.tag().substring(1)));
                all.stream().limit(8).forEach(name -> lines.add(name.copy().withStyle(ChatFormatting.GRAY)));
                if (all.size() > 8) {
                    lines.add(Component.literal("+ " + (all.size() - 8)).withStyle(ChatFormatting.GRAY));
                }
                Ui.tooltip(lines);
            }
        }

        @Override
        protected boolean press(double x, double y, int button) {
            Entry entry = button == 0 ? this.at(x, y) : null;
            if (entry != null) {
                PickScreen.this.take(entry);
            }
            return entry != null;
        }
    }
}
