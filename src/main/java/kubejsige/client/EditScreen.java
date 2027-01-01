package kubejsige.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.InputConstants;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.Nullable;
import kubejsige.Drops;
import kubejsige.Models;
import kubejsige.Net;
import kubejsige.client.ChoiceModal.Choice;
import kubejsige.client.Schema.Field;
import kubejsige.client.Schema.Kind;
import kubejsige.client.Ui.Icon;
import kubejsige.client.UiButton.Style;

/** One recipe as it lies on its table, with the rest of its fields below; or its JSON. */
final class EditScreen extends EditorScreen {
    static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    /** What the server says of a field that is not there. */
    private static final Pattern MISSING = Pattern.compile("No key (\\w+) in ");
    /** The most that fits into a packet. */
    private static final int MAX_JSON = 32000;
    private static final int HEAD = 32;
    static final int GAP = 6;

    private record Placed(AbstractWidget widget, int x, int y) {}

    interface Drawing {
        void draw(GuiGraphics g, int x, int y, int mouseX, int mouseY);
    }

    @Nullable final ResourceLocation id;
    JsonObject recipe;
    private final JsonObject original;
    private String newId = "kubejs:";
    /** The name was typed, and is not only proposed. */
    private boolean named;
    private boolean raw;
    /** What lies on the table, each thing where it was put: a pattern leaves out empty edges, a list all that is empty. */
    @Nullable private JsonElement[] cells;
    /** The pattern or the list that {@link #cells} belong to. */
    @Nullable private JsonElement laid;
    /** The JSON as typed, null while the fields are shown. */
    @Nullable private String typed;
    private Component wrong = Component.empty();

    private final Scroll scroll = new Scroll();
    private final List<Placed> body = new ArrayList<>();
    /** Lays out the recipes of mods the editor does not know. */
    @Nullable private Loose loose;
    final List<Drawing> drawings = new ArrayList<>();
    final Set<String> missing = new HashSet<>();
    @Nullable private ResearchInput research;
    /** The one that is open. */
    @Nullable private Dropdown dropdown;
    /** What {@link #build} found, until something changes. */
    @Nullable private Build build;
    private boolean built;
    private int titleEnd;
    /** The slot the mouse went down on, and whether its ingredient has been drawn over others since. */
    @Nullable private Slot pressed;
    private boolean drawn;

    /** @param id null for a new recipe */
    EditScreen(@Nullable ResourceLocation id, JsonObject recipe) {
        super(id == null ? Component.translatable(Models.types().contains(recipe.get("type").getAsString()) ? "kubejsige.create_model" : "kubejsige.new") : Component.literal(id.toString()));
        this.id = id;
        this.recipe = recipe;
        this.original = recipe.deepCopy();
    }

    String type() {
        return this.text("type");
    }

    @Nullable
    private Schema schema() {
        return Schema.TYPES.get(this.type());
    }

    /** Where the panel ends, the list of JEI is to the right of it. */
    int right() {
        return ModList.get().isLoaded("jei") ? this.width - Math.max(100, this.width / 4) - 4 : this.width;
    }

    @Override
    protected void init() {
        int w = Math.min(this.right() - 12, 620);
        this.panel((this.right() - w) / 2, 6, w, this.height - 12);
        this.body.clear();
        int right = this.left + w - 8;
        this.addRenderableWidget(new UiButton(Style.QUIET, Icon.BACK, Component.translatable("gui.back"), false, this::onClose).at(this.left + 6, this.top + 7));
        boolean narrow = w < 300;
        UiButton save = new UiButton(Style.MAIN, Icon.CHECK, Component.translatable("kubejsige.save"), !narrow, this::save);
        this.addRenderableWidget(save.at(right - save.getWidth(), this.top + 7));
        Component fields = Component.translatable(this.isDrop() ? "kubejsige.drops" : "kubejsige.fields");
        AbstractWidget view = narrow ? new UiButton(Style.PLAIN, null, this.raw ? fields : Component.literal("JSON"), true, this::toggle)
                : new Segments(List.of(fields, Component.literal("JSON")), this.raw ? 1 : 0, chosen -> this.toggle());
        this.titleEnd = right - save.getWidth() - 6 - view.getWidth();
        view.setPosition(this.titleEnd, this.top + 7);
        this.addRenderableWidget(view);
        this.scroll.area(this.left + 8, this.top + HEAD, w - 12, this.panelHeight - HEAD - 8);
        this.layout();
    }

    // ------------------------------------------------------------------ JSON

    /** @return whether what was typed is JSON, which then is the recipe */
    private boolean read() {
        if (this.typed != null) {
            try {
                JsonObject json = JsonParser.parseString(this.typed).getAsJsonObject();
                json.get("type").getAsString();
                this.recipe = json;
                this.wrong = Component.empty();
            } catch (RuntimeException e) {
                String why = e.getCause() == null ? String.valueOf(e.getMessage()) : String.valueOf(e.getCause().getMessage());
                this.wrong = Component.translatable("kubejsige.bad_json", why.lines().findFirst().orElse(""));
                return false;
            }
        }
        return true;
    }

    private void toggle() {
        if (this.raw && !this.read()) {
            this.fail(this.wrong);
        } else {
            this.typed = null;
            this.raw = !this.raw;
            this.hideNote();
        }
        this.rebuildWidgets();
    }

    private void json(int top) {
        if (this.typed == null) {
            this.typed = GSON.toJson(this.recipe);
        }
        MultiLineEditBox box = new MultiLineEditBox(this.font, this.scroll.x, this.scroll.y + top, this.scroll.w - 12, this.scroll.h - top - 14, Component.empty(), Component.literal("JSON")) {
            @Override
            protected void renderBackground(GuiGraphics g) {
                Ui.box(g, this.getX(), this.getY(), this.getWidth(), this.getHeight(), 6, 0xFF110E18, this.isFocused() ? Ui.ACCENT : Ui.LINE);
            }
        };
        box.setValue(this.typed);
        box.setValueListener(text -> {
            this.typed = text;
            this.read();
        });
        this.read();
        this.place(box, 0, top);
        this.drawings.add((g, x, y, mouseX, mouseY) -> {
            boolean good = this.wrong.getString().isEmpty();
            int line = this.scroll.y + this.scroll.h - 10;
            Ui.icon(g, good ? Icon.CHECK : Icon.WARN, x + 2, line, 9, good ? Ui.GREEN : Ui.RED);
            Ui.text(g, good ? Component.translatable("kubejsige.good_json") : this.wrong, x + 15, line + 1, this.scroll.w - 30, good ? Ui.MUTED : Ui.RED);
        });
    }

    // ------------------------------------------------------------------ saving

    private void save() {
        if (!this.read()) {
            this.fail(this.wrong);
            return;
        }
        ResourceLocation id = this.id;
        if (id == null) {
            id = this.named();
            if (id == null || id.getPath().isEmpty()) {
                this.fail(Component.translatable("kubejsige.bad_id"));
                return;
            }
            if (this.used(id)) {
                this.fail(Component.translatable("kubejsige.used_id"));
                return;
            }
        }
        String json = this.recipe.toString();
        if (json.length() > MAX_JSON) {
            this.fail(Component.translatable("kubejsige.too_long"));
            return;
        }
        EditorClient.send(Net.Action.SAVE, id, json); // the answer closes this screen, or says what is wrong
    }

    /** The name that was typed, null when it cannot be one. */
    @Nullable
    private ResourceLocation named() {
        String text = this.newId.trim();
        ResourceLocation id = ResourceLocation.tryParse(text.contains(":") ? text : "kubejs:" + text);
        return id == null ? null : Models.name(this.type(), id);
    }

    private boolean isDrop() {
        return this.id != null && Drops.is(this.id);
    }

    private boolean used(ResourceLocation id) {
        return EditorClient.changes.containsKey(id) || EditorClient.models.containsKey(id) || this.minecraft.level.getRecipeManager().byKey(id).isPresent();
    }

    /** A free name after what the recipe makes, until one is typed. */
    private void propose() {
        String of = Stream.of("result", "results", "output", "outputs", "item", "central", "entity", "block").filter(this.recipe::has).flatMap(key -> Json.names(this.recipe.get(key)).stream()).filter(name -> name.contains(":")).findFirst().orElse(null);
        if (of == null) {
            return;
        }
        String name = "kubejs:" + of.split(" ")[0].replaceFirst("^#?[^:]*:", "");
        this.newId = name;
        for (int i = 2; this.named() != null && this.used(this.named()); i++) {
            this.newId = name + "_" + i;
        }
    }

    /** What the game says of missing fields is told with their names, and shown in red. */
    @Override
    void fail(Component text) {
        List<String> keys = MISSING.matcher(text.getString()).results().map(m -> m.group(1)).distinct().toList();
        super.fail(keys.isEmpty() ? text : Component.translatable("kubejsige.missing",
                String.join(", ", keys.stream().map(k -> fieldName(k).getString()).toList())));
        if (!keys.isEmpty() && !this.raw) {
            this.missing.addAll(keys);
            this.layout();
        }
    }

    private boolean isChanged() {
        return this.typed != null && !this.read() || !this.recipe.equals(this.original);
    }

    @Override
    public void onClose() {
        if (this.isChanged()) {
            new ConfirmModal(Component.translatable("kubejsige.leave"), Component.translatable("kubejsige.leave_text"), Component.translatable("kubejsige.leave_yes"),
                    () -> this.minecraft.setScreen(ListScreen.from(this.id))).open();
        } else {
            this.minecraft.setScreen(ListScreen.from(this.id));
        }
    }

    // ------------------------------------------------------------------ mouse and keys

    /** The slots that are in view, for JEI. */
    List<Slot> slots() {
        return this.body.stream().map(Placed::widget).filter(w -> w instanceof Slot && w.visible).map(Slot.class::cast).toList();
    }

    @Nullable
    private Slot slotAt(double mouseX, double mouseY) {
        return this.scroll.over(mouseX, mouseY) ? this.slots().stream().filter(s -> s.isMouseOver(mouseX, mouseY)).findFirst().orElse(null) : null;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (this.dropdown != null) { // a click beside it only closes it
            Dropdown open = this.dropdown;
            this.dropdown = null;
            open.choose(mouseX, mouseY);
            return true;
        }
        if (this.research != null && this.research.clickList(mouseX, mouseY) || this.scroll.grab(mouseX, mouseY)) {
            return true;
        }
        this.pressed = button == 0 ? this.slotAt(mouseX, mouseY) : null;
        this.drawn = false;
        if (this.pressed != null) {
            this.setFocused(null);
            return true;
        }
        if (!this.scroll.over(mouseX, mouseY)) { // what is scrolled away is under the head
            this.body.forEach(p -> p.widget().visible = false);
        }
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        this.setFocused(null);
        return false;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double byX, double byY) {
        if (this.scroll.drag(mouseY)) {
            return true;
        }
        if (this.pressed != null) {
            Slot over = this.slotAt(mouseX, mouseY);
            if (over != null && over.cell >= 0 && this.pressed.cell >= 0 && over.cell != this.pressed.cell && this.pressed.value != null) {
                this.drawn = true;
                if (!this.pressed.value.equals(over.value)) {
                    over.put(this.pressed.value.deepCopy(), false);
                }
            }
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, byX, byY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (this.scroll.release()) {
            return true;
        }
        Slot slot = this.pressed;
        this.pressed = null;
        if (slot != null) {
            if (!this.drawn && slot.isMouseOver(mouseX, mouseY)) {
                slot.choose();
            }
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double sideways, double turned) {
        this.dropdown = null;
        return super.mouseScrolled(mouseX, mouseY, sideways, turned) || this.scroll.scrolled(mouseX, mouseY, turned);
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (this.dropdown != null) {
            Dropdown open = this.dropdown;
            this.dropdown = null; // choosing may put another in its place
            if (open.press(key)) {
                this.dropdown = open;
            }
            return true;
        }
        if (this.research != null && this.research.open() && (key == InputConstants.KEY_ESCAPE || key == InputConstants.KEY_TAB)) {
            if (key == InputConstants.KEY_TAB) {
                return this.research.keyPressed(key, scan, modifiers);
            }
            this.research.shut();
            return true;
        }
        if (key == InputConstants.KEY_S && Screen.hasControlDown()) {
            this.save();
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    // ------------------------------------------------------------------ drawing

    @Override
    protected void drawPanel(GuiGraphics g, int mouseX, int mouseY) {
        int x = this.left + 48;
        ItemStack mob = this.isDrop() ? Drops.icon(this.id) : null;
        g.renderItem(mob != null ? mob : Schema.icon(this.type()), x - 21, this.top + 8);
        int room = this.titleEnd - x - 6;
        Component type = Schema.name(this.type());
        Ui.text(g, mob != null ? mob.getHoverName() : this.id == null ? this.title : type, x, this.top + 7, room, Ui.TEXT);
        Ui.text(g, mob != null || this.id == null ? type : this.title, x, this.top + 17, room, Ui.MUTED);
    }

    @Override
    protected void drawOver(GuiGraphics g, int mouseX, int mouseY, float partial) {
        boolean free = this.dropdown == null && this.scroll.over(mouseX, mouseY) && (this.research == null || !this.research.over(mouseX, mouseY));
        int hoverX = free ? mouseX : -1000;
        int hoverY = free ? mouseY : -1000;
        this.scroll.begin(g);
        int y = this.scroll.y - this.scroll.offset();
        for (Drawing drawing : this.drawings) {
            drawing.draw(g, this.scroll.x, y, hoverX, hoverY);
        }
        for (Placed p : this.body) {
            p.widget().setPosition(this.scroll.x + p.x(), y + p.y());
            p.widget().visible = p.widget().getY() < this.scroll.y + this.scroll.h && p.widget().getY() + p.widget().getHeight() > this.scroll.y;
            p.widget().render(g, hoverX, hoverY, partial);
        }
        this.scroll.end(g, mouseX, mouseY);
        if (this.research != null) {
            this.research.drawList(g, mouseX, mouseY);
        }
        if (this.dropdown != null) {
            this.dropdown.drawList(g, mouseX, mouseY);
        }
    }

    // ------------------------------------------------------------------ the layout: everything is placed from the top of what scrolls

    void show(Dropdown opened) {
        this.dropdown = opened;
    }

    /** What has to be built for the recipe as it is now. */
    @Nullable
    Build build() {
        if (!this.built) {
            this.build = Build.of(this.type(), this.recipe);
            this.built = true;
        }
        return this.build;
    }

    void preview(int x, int y, int width, int height) {
        this.place(new Preview(this::build, width, height, false), x, y);
    }

    void place(AbstractWidget widget, int x, int y) {
        this.addWidget(widget);
        widget.setPosition(this.scroll.x + x, this.scroll.y - this.scroll.offset() + y);
        this.body.add(new Placed(widget, x, y));
    }

    void card(int index, int y, int height, boolean wrong) {
        int width = this.width();
        this.drawings.add(index, (g, x, top, mouseX, mouseY) -> Ui.box(g, x, top + y, width, height, 7, Ui.CARD, wrong ? Ui.RED : Ui.LINE));
    }

    void word(Component text, int x, int y, int room, int color, boolean centered) {
        this.drawings.add((g, left, top, mouseX, mouseY) -> {
            if (centered) {
                Ui.centered(g, text, left + x, top + y, room, color);
            } else {
                Ui.text(g, text, left + x, top + y, room, color);
            }
        });
    }

    /** The name of a field, which explains itself under the mouse. */
    void label(String key, int x, int y, int room) {
        Component name = fieldName(key);
        String help = "kubejsige.help." + key;
        this.word(name, x, y, room, Ui.MUTED, false);
        if (I18n.exists(help)) {
            int width = Math.min(room, this.font.width(name) + 11);
            this.word(Component.literal("?"), x + width - 6, y, 8, Ui.tone(0xFF6F6590), false);
            this.drawings.add((g, left, top, mouseX, mouseY) -> {
                if (Ui.inside(mouseX, mouseY, left + x, top + y - 1, width, 11)) {
                    Ui.tooltip(this.font.split(Component.translatable(help), 200).stream().map(line -> {
                        StringBuilder text = new StringBuilder();
                        line.accept((i, style, c) -> text.appendCodePoint(c) != null);
                        return (Component) Component.literal(text.toString());
                    }).toList());
                }
            });
        }
    }

    static Component fieldName(String key) {
        return Component.translatableWithFallback("kubejsige.field." + key, Schema.words(key));
    }

    int width() {
        return this.scroll.w - 8;
    }

    /** Puts all there anew, as a slot more or less moves the others. */
    void layout() {
        this.built = false;
        this.dropdown = null;
        this.body.forEach(p -> this.removeWidget(p.widget()));
        this.body.clear();
        this.drawings.clear();
        this.research = null;
        int y = 0;
        if (this.id == null) {
            if (!this.named) {
                this.propose();
            }
            Input name = new Input(null, this.width() - 16, Component.translatable("kubejsige.id"));
            name.setMaxLength(200);
            name.setValue(this.newId);
            name.setResponder(text -> {
                this.newId = text;
                this.named = true;
            });
            this.card(0, y, 38, false);
            this.label(Models.types().contains(this.type()) ? "data_model" : "id", 8, y + 5, this.width() - 16);
            this.place(name, 8, y + 15);
            y += 38 + GAP;
        }
        if (this.raw) {
            this.json(y);
            this.scroll.content(0);
            return;
        }
        if (this.isDrop()) {
            this.scroll.content(new LootFields(this).draw(y) - GAP);
            return;
        }
        Schema schema = this.schema();
        if (schema == null) {
            if (this.loose == null || !this.loose.type.equals(this.type())) {
                this.loose = new Loose(this);
            }
            int end = this.loose.draw(y);
            if (end > y) {
                this.scroll.content(end - GAP);
                return;
            }
        }
        if (schema == null || schema.fields().isEmpty()) {
            this.card(this.drawings.size(), y, 40, false);
            this.word(Component.translatable("kubejsige.no_fields"), this.width() / 2, y + 16, this.width() - 16, Ui.MUTED, true);
            return;
        }
        y = this.table(schema, null, y);
        for (Field field : schema.fields()) {
            if (field.kind() == Kind.ASPECTS || field.kind() == Kind.PRIMALS) {
                y = this.aspects(field, y);
            }
        }
        y = this.details(schema.fields().stream().filter(f -> switch (f.kind()) {
            case INT, DECIMAL, TEXT, RESEARCH, FLAG, COMPONENTS -> true;
            default -> false;
        }).toList(), y);
        this.scroll.content(y - GAP);
    }

    /** A field was changed: what was said about it may no longer be so. */
    void changed(String key) {
        this.built = false;
        this.missing.remove(key);
        this.hideNote();
    }

    private void put(String key, @Nullable JsonElement value) {
        if (value == null) {
            this.recipe.remove(key);
        } else {
            this.recipe.add(key, value);
        }
        this.changed(key);
        this.layout();
    }

    private void putText(String key, String text) {
        if (text.isEmpty()) {
            this.recipe.remove(key);
        } else {
            this.recipe.addProperty(key, text);
        }
        this.changed(key);
    }

    private void putNumber(String key, @Nullable BigDecimal number) {
        if (number == null) {
            this.recipe.remove(key);
        } else {
            this.recipe.addProperty(key, number);
        }
        this.changed(key);
    }

    private String text(String key) {
        return this.recipe.has(key) && this.recipe.get(key).isJsonPrimitive() ? this.recipe.get(key).getAsString() : "";
    }

    private JsonArray array(String key) {
        return this.recipe.has(key) && this.recipe.get(key).isJsonArray() ? this.recipe.getAsJsonArray(key) : new JsonArray();
    }

    // ------------------------------------------------------------------ the table with the slots

    /**
     * How the slots of a table lie.
     *
     * @param zoom how many times bigger the things in them are
     * @param head the room above the grid
     */
    private record Fit(float zoom, int slot, int step, int result, int x, int head) {}

    /**
     * The biggest slots that fit in the window with the whole table. One pixel of an item takes whole pixels of the screen.
     *
     * @param grows false for the common table, whose slots stay as they are
     * @param out the least width of what is made
     * @param wide the width of the choices, which stand in the corner: beside the grid, or above it
     * @param choices how many there are, one under another
     */
    private Fit fit(int size, boolean grows, int out, int wide, int choices, int y) {
        int gui = (int) this.minecraft.getWindow().getGuiScale();
        for (int pixels = grows ? 3 * gui : gui; ; pixels--) {
            int slot = grows ? 2 * Mth.positiveCeilDiv(9 * pixels, gui) : 20;
            int step = grows ? slot + 1 : 22;
            int result = 2 * Mth.positiveCeilDiv(14 * pixels, gui);
            int grid = (size - 1) * step + slot;
            int all = grid + 52 + Math.max(out, result);
            int x = Math.max(6, (this.width() - all) / 2);
            boolean under = grid - result >= 40 * choices + 22; // what is made has room under the choices
            int left = choices == 0 ? x : Math.min(x, this.width() - 14 - wide - (under ? grid : all));
            boolean beside = left >= 6;
            int head = beside ? 0 : 24;
            if (pixels == gui || all + 12 <= this.width() && y + head + grid + 20 <= this.scroll.h) {
                return new Fit((float) pixels / gui, slot, step, result, beside ? left : x, head);
            }
        }
    }

    /** @param choice of the table that makes the recipe, where there are more */
    int table(Schema schema, @Nullable UiButton choice, int y) {
        List<Field> single = schema.fields().stream().filter(f -> f.kind() == Kind.INGREDIENT).toList();
        boolean ring = schema.has("components");
        boolean grid = schema.has("pattern") || schema.has("ingredients");
        int around = this.array("components").size() + 1; // one more to add to
        int radius = Math.max(36, Mth.ceil(around * 23 / Mth.TWO_PI));
        int size = grid ? Grid.size(this.recipe) : 0;
        String table = Grid.table(this.recipe);
        int outWidth = schema.has("result") ? 60 : 96;
        boolean low = y + 24 + 19 * size + 20 > this.scroll.h; // too low a window for the choices above the grid
        AbstractWidget shapes = this.shapes(size, low);
        if (choice != null && low) {
            choice.setWidth(Math.min(choice.getWidth(), this.width() - 19 * size - 20));
        }
        int choices = (choice == null ? 0 : 1) + (shapes == null ? 0 : 1);
        int corner = Math.max(choice == null ? 0 : choice.getWidth(), shapes == null ? 0 : shapes.getWidth());
        boolean grows = size > 3 || grid && table != null;
        Fit fit = grows || choices > 0 ? this.fit(size, grows, outWidth, corner, choices, y) : new Fit(1.0F, 20, 22, 28, -1, 0);
        outWidth = Math.max(outWidth, fit.result);
        int wide = (size - 1) * fit.step + fit.slot;
        int inWidth = ring ? 2 * radius + 20 : grid ? wide : single.size() * 50;
        int inHeight = ring ? inWidth : grid ? wide : 34;
        boolean preview = this.build() != null;
        int side = preview && this.width() >= 380 ? 170 : 0; // beside the table, or else below it
        int height = fit.head + Math.max(Math.max(inHeight, 50) + 20, side == 0 ? 0 : 130);
        int x = fit.x >= 0 ? fit.x : Math.max(6, (this.width() - side - inWidth - 52 - outWidth) / 2);
        int middle = y + (fit.head + height) / 2;
        this.card(this.drawings.size(), y, height, false);
        int right = this.width() - 6;
        int line = y + 6;
        if (choice != null) {
            if (shapes != null && fit.head > 0) { // side by side above the grid
                choice.setWidth(Math.min(choice.getWidth(), right - 10 - shapes.getWidth()));
            }
            this.place(choice, right - choice.getWidth(), line);
            right -= fit.head > 0 ? choice.getWidth() + 4 : 0;
            line += fit.head > 0 ? 0 : 20;
        }
        if (shapes != null) {
            this.place(shapes, right - shapes.getWidth(), line);
        }

        if (ring) {
            this.ring(x + inWidth / 2, middle, radius, around);
        } else if (grid) {
            String key = schema.has("pattern") ? "pattern" : "ingredients";
            if (this.cells == null || this.cells.length != size * size || this.laid != this.recipe.get(key)) {
                this.cells = Grid.read(this.recipe, size);
                this.laid = this.recipe.get(key);
            }
            this.cells(x, middle - wide / 2, size, fit, key, i -> this.cells[i], (i, value) -> {
                this.cells[i] = value;
                this.writeCells(key, size);
            }, which -> {
                Arrays.setAll(this.cells, i -> this.cells[i] != null && which.test(this.cells[i]) ? null : this.cells[i]);
                this.writeCells(key, size);
            });
        } else {
            for (int i = 0; i < single.size(); i++) {
                String key = single.get(i).key();
                int at = x + i * 50 + 25;
                this.place(this.slot(Kind.INGREDIENT, -1, key, this.recipe.get(key), value -> this.put(key, value)), at - 10, middle - 16);
                this.word(fieldName(key), at, middle + 8, single.size() == 1 ? 90 : 48, Ui.MUTED, true);
            }
        }

        int arrow = x + inWidth + 26;
        ItemStack station = table != null ? Ui.stack(table) : Schema.icon(this.type());
        boolean loose = schema.has("ingredients");
        this.drawings.add((g, left, top, mouseX, mouseY) -> {
            g.renderItem(station, left + arrow - 8, top + middle - 23);
            Ui.icon(g, Icon.ARROW, left + arrow - 9, top + middle - 8, 18, Ui.tone(0xFF8478A8));
            if (loose) {
                Ui.icon(g, Icon.SHUFFLE, left + arrow - 6, top + middle + 10, 12, Ui.MUTED);
                if (Ui.inside(mouseX, mouseY, left + arrow - 8, top + middle + 8, 16, 16)) {
                    Ui.tooltip(Component.translatable("kubejsige.loose"));
                }
            }
        });
        this.out(schema, fit, x + inWidth + 52 + outWidth / 2, middle);
        if (side > 0) {
            this.preview(this.width() - side, y + 6, side - 6, height - 12);
        } else if (preview) {
            this.card(this.drawings.size(), y + height + GAP, 130, false);
            this.preview(6, y + height + GAP + 6, this.width() - 12, 118);
            height += GAP + 130;
        }
        return y + height + GAP;
    }

    private interface Cell {
        @Nullable JsonElement get(int index);
    }

    private interface SetCell {
        void set(int index, @Nullable JsonElement value);
    }

    /** The choice whether the places matter, for the tables with recipes of both kinds. */
    @Nullable
    private AbstractWidget shapes(int size, boolean low) {
        boolean shaped = Grid.SHAPELESS.containsKey(this.type());
        String other = shaped ? Grid.SHAPELESS.get(this.type()) : Grid.SHAPELESS.inverse().get(this.type());
        if (other == null) {
            return null;
        }
        List<Component> words = List.of(Component.translatable("kubejsige.shaped"), Component.translatable("kubejsige.shapeless"));
        Runnable change = () -> { // the things stay where they are
            this.recipe.addProperty("type", other);
            List.of("pattern", "key", "ingredients").forEach(this.recipe::remove);
            this.writeCells(shaped ? "ingredients" : "pattern", size);
        };
        return low ? new UiButton(Style.PLAIN, Icon.ARROW, words.get(shaped ? 1 : 0), true, change)
                : new Segments(words, shaped ? 0 : 1, chosen -> change.run());
    }

    private void writeCells(String key, int size) {
        if (key.equals("pattern")) {
            Grid.write(this.recipe, this.cells, size);
            this.changed("key");
        } else {
            Grid.writeList(this.recipe, this.cells);
        }
        this.laid = this.recipe.get(key);
        this.changed(key);
        this.layout();
    }

    /** @param size the side of the table */
    private void cells(int x, int y, int size, Fit fit, String key, Cell get, SetCell set, Consumer<Predicate<JsonElement>> sweep) {
        for (int i = 0; i < size * size; i++) {
            int cell = i;
            Slot slot = this.slot(Kind.INGREDIENT, key.equals("pattern") ? i : -1, key, get.get(i), value -> set.set(cell, value));
            slot.zoom(fit.zoom, fit.slot);
            slot.sweep = sweep;
            this.place(slot, x + i % size * fit.step, y + i / size * fit.step);
        }
    }

    private Slot slot(Kind kind, int cell, String key, @Nullable JsonElement value, Consumer<JsonElement> set) {
        return new Slot(kind, cell, fieldName(key), value, this.missing.contains(key), set);
    }

    /** Changes one of a list, or adds to its end. */
    private void putIn(String key, int index, @Nullable JsonElement value) {
        JsonArray array = this.array(key);
        if (index >= array.size()) {
            if (value != null) {
                array.add(value);
            }
        } else if (value == null) {
            array.remove(index);
        } else {
            array.set(index, value);
        }
        this.put(key, array.isEmpty() ? null : array);
    }

    /** Takes away those of a list. */
    private void sweep(String key, Predicate<JsonElement> which) {
        JsonArray array = this.array(key);
        array.asList().removeIf(which);
        this.put(key, array.isEmpty() ? null : array);
    }

    /** The altar from above: the central item among the pedestals. */
    private void ring(int x, int y, int radius, int around) {
        this.drawings.add((g, left, top, mouseX, mouseY) -> Ui.circle(g, left + x, top + y, radius, Ui.tone(0xFF4A3F6A)));
        this.drawings.add((g, left, top, mouseX, mouseY) -> Ui.round(g, left + x - 16, top + y - 16, 32, 32, 16, Ui.tone(0xFF2D2542)));
        this.place(this.slot(Kind.INGREDIENT, -1, "central", this.recipe.get("central"), value -> this.put("central", value)), x - 10, y - 10);
        JsonArray array = this.array("components");
        for (int i = 0; i < around; i++) {
            float angle = i * Mth.TWO_PI / around - Mth.HALF_PI;
            int index = i;
            Slot slot = this.slot(Kind.INGREDIENT, -1, "components", i < array.size() ? array.get(i) : null, value -> this.putIn("components", index, value));
            slot.sweep = which -> this.sweep("components", which);
            this.place(slot, x + Math.round(radius * Mth.cos(angle)) - 10, y + Math.round(radius * Mth.sin(angle)) - 10);
        }
    }

    /** What comes out of it. */
    private void out(Schema schema, Fit fit, int x, int y) {
        Field result = schema.fields().stream().filter(f -> f.key().equals("result")).findFirst().orElse(null);
        if (result != null) {
            JsonElement value = this.recipe.get("result");
            boolean counted = result.kind() == Kind.RESULT;
            Slot slot = this.slot(result.kind(), -1, "result", value, changed -> this.put("result", changed));
            slot.zoom(fit.zoom, fit.result);
            int top = y - fit.result / 2 - (counted ? 11 : 0);
            this.place(slot, x - fit.result / 2, top);
            if (counted) {
                String count = value != null && value.isJsonObject() && value.getAsJsonObject().has("count") ? value.getAsJsonObject().get("count").getAsString() : "1";
                NumberField field = new NumberField(56, Component.translatable("kubejsige.count"), null, count, false, 1, 2, number -> {
                    if (this.recipe.has("result") && this.recipe.get("result").isJsonObject()) {
                        this.recipe.getAsJsonObject("result").addProperty("count", number == null || number.signum() == 0 ? 1 : number.intValue());
                    }
                });
                field.setTooltip(Tooltip.create(Component.translatable("kubejsige.count")));
                this.place(field, x - 28, top + fit.result + 4);
            }
        } else if (schema.has("enchantment")) {
            List<Thaum.Known> all = Thaum.enchantments();
            Thaum.Known now = all.stream().filter(e -> e.key().equals(this.text("enchantment"))).findFirst().orElse(all.getFirst());
            UiButton button = new Dropdown(this, now.name(), true, () -> all.stream().map(e -> new Choice(
                    e.name(), null, (g, left, top) -> g.renderItem(Ui.stack("minecraft:enchanted_book"), left, top), () -> e == now, () -> {
                        this.recipe.addProperty("enchantment", e.key());
                        this.layout();
                    })).toList());
            button.setWidth(Math.min(96, button.getWidth()));
            this.place(button, x - button.getWidth() / 2, y - 9);
        } else if (schema.has("central")) { // the central item again, changed
            List<ItemStack> central = this.recipe.has("central") ? Json.stacks(this.recipe.get("central"), false) : List.of();
            this.drawings.add((g, left, top, mouseX, mouseY) -> {
                Ui.box(g, left + x - 14, top + y - 22, 28, 28, 5, Ui.FIELD, Ui.tone(0xFF473D62));
                if (!central.isEmpty()) {
                    g.renderItem(central.getFirst(), left + x - 8, top + y - 16);
                }
                g.pose().pushPose();
                g.pose().translate(0.0F, 0.0F, 200.0F);
                Ui.icon(g, Icon.SPARK, left + x + 6, top + y - 26, 11, Ui.GOLD);
                g.pose().popPose();
            });
            this.word(Component.translatable(schema.has("charge") ? "kubejsige.out_runic" : "kubejsige.out_upgrade"), x, y + 11, 96, Ui.MUTED, true);
        } else { // a recipe that does not say what it makes, as its type always makes the same
            ItemStack made = Ui.stack(this.type());
            if (!made.isEmpty()) {
                this.drawings.add((g, left, top, mouseX, mouseY) -> {
                    Ui.box(g, left + x - fit.result / 2, top + y - fit.result / 2, fit.result, fit.result, 5, Ui.FIELD, Ui.tone(0xFF473D62));
                    g.pose().pushPose();
                    g.pose().translate(left + x - 8 * fit.zoom, top + y - 8 * fit.zoom, 0.0F);
                    g.pose().scale(fit.zoom, fit.zoom, 1.0F);
                    g.renderItem(made, 0, 0);
                    g.pose().popPose();
                });
            }
        }
    }

    // ------------------------------------------------------------------ aspects

    private int amount(String key, String aspect) {
        return this.recipe.has(key) && this.recipe.getAsJsonObject(key).has(aspect) ? this.recipe.getAsJsonObject(key).get(aspect).getAsInt() : 0;
    }

    private void putAspect(String key, String aspect, int amount) {
        JsonObject all = this.recipe.has(key) ? this.recipe.getAsJsonObject(key) : new JsonObject();
        if (amount == 0) {
            all.remove(aspect);
        } else {
            all.addProperty(aspect, amount);
        }
        if (all.isEmpty()) {
            this.recipe.remove(key);
        } else {
            this.recipe.add(key, all);
        }
        this.changed(key);
    }

    private int aspects(Field field, int y) {
        String key = field.key();
        boolean primals = field.kind() == Kind.PRIMALS;
        List<Thaum.Known> all = Thaum.aspects(primals).stream().filter(a -> primals || this.amount(key, a.key()) > 0).toList();
        int index = this.drawings.size();
        this.label(key, 8, y + 7, this.width() - 100);
        int row = y + 19;
        if (!primals) {
            UiButton add = new UiButton(Style.PLAIN, Icon.PLUS, Component.translatable("kubejsige.add_aspect"), true, () -> this.chooseAspects(key));
            this.place(add, this.width() - 6 - add.getWidth(), y + 5);
            row = y + 27;
        }
        int fit = (this.width() - 12) / 78;
        int columns = !primals ? Math.max(1, fit) : (this.width() - 12) / 66 >= 6 ? 6 : fit >= 3 ? 3 : 2; // the six never leave one alone
        int cell = Math.min(98, (this.width() - 12) / columns);
        int i = 0;
        for (Thaum.Known aspect : all) {
            NumberField amount = new NumberField(cell - 4, aspect.name(), (g, left, top, some) -> {
                Thaum.drawAspect(g, aspect.key(), left, top);
                if (!some) {
                    g.fill(left, top, left + 16, top + 16, 200, 0xA0110E18);
                }
            }, String.valueOf(this.amount(key, aspect.key())), false, 0, 4, number -> {
                this.putAspect(key, aspect.key(), number == null ? 0 : number.intValue());
                if (!primals && number != null && number.signum() == 0) {
                    this.layout();
                }
            });
            amount.setTooltip(Tooltip.create(aspect.name().copy().append("\n").append(aspect.detail().copy().withColor(Ui.MUTED))));
            this.place(amount, 8 + i % columns * cell, row + i / columns * 22);
            i++;
        }
        if (all.isEmpty()) {
            this.word(Component.translatable("kubejsige.no_aspects"), 8, row + 1, this.width() - 16, Ui.tone(0xFF7A7193), false);
        }
        int height = row - y + Math.max(all.isEmpty() ? 14 : 22, (i + columns - 1) / columns * 22) + 3;
        this.card(index, y, height, this.missing.contains(key));
        return y + height + GAP;
    }

    private void chooseAspects(String key) {
        new ChoiceModal(Component.translatable("kubejsige.choose_aspects"), Thaum.aspects(false).stream().map(a -> new Choice(a.name(), a.detail(),
                (g, x, y) -> Thaum.drawAspect(g, a.key(), x, y), () -> this.amount(key, a.key()) > 0, () -> {
                    this.putAspect(key, a.key(), this.amount(key, a.key()) > 0 ? 0 : 5);
                    this.layout();
                })).toList(), true).open();
    }

    // ------------------------------------------------------------------ the other fields

    private int details(List<Field> fields, int y) {
        if (fields.isEmpty()) {
            return y;
        }
        int index = this.drawings.size();
        int columns = this.width() >= 250 ? 2 : 1;
        int narrow = (this.width() - 16 - (columns - 1) * 10) / columns;
        int column = 0;
        int row = y + 7;
        for (Field field : fields.stream().sorted(Comparator.comparing(f -> f.kind() != Kind.RESEARCH)).toList()) { // the most used first
            boolean wide = field.kind() == Kind.RESEARCH || field.kind() == Kind.COMPONENTS;
            if (wide && column > 0) {
                column = 0;
                row += 33;
            }
            int width = wide ? this.width() - 16 : narrow;
            int x = 8 + column * (narrow + 10);
            this.label(field.key(), x, row, width);
            this.place(this.control(field, width), x, row + 10);
            if (wide || ++column == columns) {
                column = 0;
                row += 33;
            }
        }
        int height = row + (column > 0 ? 33 : 0) - y;
        this.card(index, y, height, fields.stream().anyMatch(f -> this.missing.contains(f.key())));
        return y + height + GAP;
    }

    private AbstractWidget control(Field field, int width) {
        String key = field.key();
        return switch (field.kind()) {
            case INT, DECIMAL -> new NumberField(Math.min(width, 110), fieldName(key), null, this.text(key), field.kind() == Kind.DECIMAL, 0, 8, number -> this.putNumber(key, number));
            case RESEARCH -> this.research = new ResearchInput(width, fieldName(key), this.text(key), text -> this.putText(key, text));
            case FLAG -> new Toggle(width, Component.translatable("kubejsige." + key), this.recipe.has(key) && this.recipe.get(key).getAsBoolean(), on -> {
                this.recipe.addProperty(key, on);
                this.changed(key);
            });
            case COMPONENTS -> this.components(key, width);
            default -> {
                Input input = new Input(null, width, fieldName(key));
                input.setValue(this.text(key));
                input.moveCursorToStart(false); // shows the beginning
                input.setResponder(text -> this.putText(key, text));
                yield input;
            }
        };
    }

    /** Components are JSON; what is not is kept as text, which the server then refuses. */
    private Input components(String key, int width) {
        Input input = new Input(null, width, fieldName(key));
        input.setHint(Component.literal("{\"minecraft:enchantment_glint_override\": true}").withColor(Ui.tone(0xFF5A5074)));
        input.setValue(this.recipe.has(key) ? this.recipe.get(key).toString() : "");
        input.moveCursorToStart(false);
        input.setResponder(text -> {
            try {
                this.recipe.add(key, JsonParser.parseString(text).getAsJsonObject());
                input.wrong = false;
                this.changed(key);
            } catch (RuntimeException e) {
                this.putText(key, text);
                input.wrong = true;
            }
        });
        return input;
    }
}
