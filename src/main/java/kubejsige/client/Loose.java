package kubejsige.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Stream;
import kubejsige.Models;
import kubejsige.client.ChoiceModal.Choice;
import kubejsige.client.Schema.Field;
import kubejsige.client.Schema.Kind;
import kubejsige.client.Ui.Icon;
import kubejsige.client.UiButton.Style;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * Lays out a recipe of which nothing but the JSON is known. Items and fluids get slots, the rest gets fields by its
 * kind, and the other recipes of the type tell which fields can be added or left out.
 */
final class Loose {
    /** A small field with its name above. */
    private static final int ROW = 33;
    private static final int NAME = 11;
    /** The fields of a display that have sliders. */
    private static final Set<String> FIGURE = Set.of("scale", "x_offset", "y_offset", "z_offset");
    /** Fields that are only in the JSON. The conditions say which mod has to be there. */
    private static final Set<String> HIDDEN = Set.of("type", "neoforge:conditions");

    final String type;
    private final EditScreen screen;
    private final Samples samples;
    /** The recipe had a grid, so an empty one is still drawn. */
    private boolean grid;

    Loose(EditScreen screen) {
        this.screen = screen;
        this.type = screen.type();
        this.samples = new Samples(this.type);
    }

    /** Where the next small field goes: beside the last one, or below when the row is full. */
    private static final class Flow {
        final int left;
        final int right;
        int x;
        int y;

        Flow(int left, int right, int y) {
            this.left = left;
            this.right = right;
            this.x = left;
            this.y = y;
        }

        int take(int width) {
            if (this.x > this.left && this.x + width > this.right) {
                this.end();
            }
            int at = this.x;
            this.x += width + 8;
            return at;
        }

        int room() {
            return this.right - this.left;
        }

        void end() {
            if (this.x > this.left) {
                this.x = this.left;
                this.y += ROW;
            }
        }
    }

    /** @return where it ends, the same y when there is nothing to show */
    int draw(int y) {
        JsonObject recipe = this.screen.recipe;
        List<String> keys = new ArrayList<>(recipe.keySet());
        keys.removeAll(HIDDEN);
        Boolean shaped = Grid.AVARITIA.get(this.type);
        boolean list = shaped == Boolean.FALSE && (!recipe.has("ingredients") || recipe.get("ingredients").isJsonArray() && Grid.need(recipe) <= Grid.MOST);
        this.grid = list || Grid.fits(recipe) || !recipe.has("pattern") && (this.grid || shaped == Boolean.TRUE);
        Set<String> drawn = new HashSet<>();
        if (this.grid) {
            List<Field> fields = new ArrayList<>(List.of(list ? new Field("ingredients", Kind.LIST) : new Field("pattern", Kind.GRID)));
            if (shaped != null && this.samples.missing("", recipe).contains("result") || recipe.has("result") && recipe.get("result").isJsonObject() && Set.of("id", "count", "components").containsAll(recipe.getAsJsonObject("result").keySet())) {
                fields.add(new Field("result", Kind.RESULT));
            }
            fields.forEach(f -> drawn.add(f.key()));
            if (!list) {
                drawn.add("key");
            }
            UiButton choice = null;
            if (recipe.has("tier") && Grid.table(recipe) instanceof String now) {
                drawn.add("tier");
                choice = this.tables(now, tier -> {
                    recipe.add("tier", tier);
                    this.screen.changed("tier");
                });
            }
            keys.removeAll(drawn);
            y = this.screen.table(new Schema("", fields), choice, y);
        }

        List<String> used = keys.stream().filter(this::isSlots).toList();
        List<String> in = used.stream().filter(k -> !Shape.MADE.matcher(k).find()).toList();
        List<String> out = used.stream().filter(k -> Shape.MADE.matcher(k).find()).toList();
        int width = this.screen.width();
        if (!used.isEmpty()) {
            int index = this.screen.drawings.size();
            boolean both = !in.isEmpty() && !out.isEmpty();
            boolean beside = both && width >= 300;
            int middle = width * 11 / 20;
            Flow left = new Flow(8, beside ? middle - 16 : width - 8, y + 7);
            this.fields(left, "", recipe, in);
            left.end();
            if (both) {
                int arrowX = beside ? middle - 9 : width / 2 - 9;
                int arrowY = beside ? y + 19 : left.y;
                this.screen.drawings.add((g, x, top, mouseX, mouseY) -> Ui.icon(g, beside ? Icon.ARROW : Icon.DOWN, x + arrowX, top + arrowY, 18, Ui.tone(0xFF8478A8)));
            }
            Flow right = beside ? new Flow(middle + 16, width - 8, y + 7) : new Flow(8, width - 8, left.y + (both ? 22 : 0));
            this.fields(right, "", recipe, out);
            right.end();
            if (this.screen.build() != null) {
                Flow free = beside ? right : left; // what the recipe makes is shorter than what it takes
                free.y = Math.max(free.y, beside ? 0 : right.y);
                int height = beside ? Mth.clamp(left.y - free.y - 6, 120, 190) : 130;
                this.screen.preview(free.left, free.y, free.right - free.left, height);
                free.y += height + 6;
            }
            int bottom = Math.max(left.y, right.y) + 1;
            this.screen.card(index, y, bottom - y, false);
            y = bottom + EditScreen.GAP;
        }

        List<String> rest = keys.stream().filter(k -> !used.contains(k)).toList();
        List<String> more = this.samples.missing("", recipe).stream().filter(k -> !HIDDEN.contains(k) && !drawn.contains(k)).toList();
        if (!rest.isEmpty() || !more.isEmpty()) {
            int index = this.screen.drawings.size();
            Flow flow = new Flow(8, width - 8, y + 7);
            this.fields(flow, "", recipe, rest);
            flow.end();
            if (!more.isEmpty()) {
                this.screen.place(new UiButton(Style.PLAIN, Icon.PLUS, Component.translatable("kubejsige.add_field"), true, () -> this.add("", recipe, more)), 8, flow.y);
                flow.y += 23;
            }
            this.screen.card(index, y, flow.y + 2 - y, false);
            y = flow.y + 2 + EditScreen.GAP;
        }
        return y;
    }

    private boolean isSlots(String key) {
        JsonElement value = this.screen.recipe.get(key);
        JsonElement example = value.isJsonArray() && value.getAsJsonArray().isEmpty() ? this.samples.example("." + key) : null;
        return !this.isMob("." + key) && Shape.holds(key, example == null ? value : example);
    }

    private void fields(Flow flow, String path, JsonObject object, Collection<String> keys) {
        for (String key : keys) {
            // the id here is of a thing, not of the recipe
            this.value(flow, path + "." + key, key, EditScreen.fieldName(key.equals("id") ? "name" : key), object.get(key), now -> {
                if (now == null) {
                    object.remove(key);
                } else {
                    object.add(key, now);
                }
            }, this.samples.optional(path, key));
        }
    }

    /**
     * @param set gets null when the field goes away
     * @param optional whether the recipe can do without the field
     */
    private void value(Flow flow, String path, String key, Component name, JsonElement value, Consumer<JsonElement> set, boolean optional) {
        Consumer<JsonElement> write = now -> {
            set.accept(now);
            this.screen.changed(key);
        };
        Consumer<JsonElement> replace = now -> {
            write.accept(now);
            this.screen.layout();
        };
        Runnable remove = optional ? () -> replace.accept(null) : null;
        Shape.Is is = this.isMob(path) ? null : Shape.of(key, value); // some mobs have the name of an item
        if (is != null) {
            JsonObject object = value.isJsonObject() ? value.getAsJsonObject() : new JsonObject();
            List<String> more = this.samples.missing(path, object).stream().filter(k -> !Shape.isName(k)).toList();
            int x = flow.take(Math.max(20, this.nameWidth(name, remove, more)));
            this.name(key, name, x, flow.y, remove, object, path, more);
            this.screen.place(new Slot(is, name, value, value, this.screen.missing.contains(key), optional, replace), x, flow.y + NAME);
            this.fields(flow, path, object, Shape.beside(value));
        } else if (value.isJsonArray()) {
            this.list(flow, path, key, name, value.getAsJsonArray(), remove);
        } else if (value.isJsonObject()) {
            this.group(flow, path, key, name, value.getAsJsonObject(), remove);
        } else if (value.isJsonPrimitive()) {
            this.primitive(flow, path, key, name, value.getAsJsonPrimitive(), write, remove);
        }
    }

    private void primitive(Flow flow, String path, String key, Component name, JsonPrimitive value, Consumer<JsonElement> write, @Nullable Runnable remove) {
        int nameWidth = this.nameWidth(name, remove, List.of());
        if (this.isMob(path)) {
            UiButton mob = new UiButton(Style.PLAIN, Icon.DOWN, Mobs.name(value.getAsString()), true, () -> this.chooseMob(chosen -> {
                write.accept(chosen);
                this.screen.layout();
            }));
            mob.setTooltip(Tooltip.create(Component.literal(value.getAsString())));
            int x = flow.take(Math.max(nameWidth, mob.getWidth()));
            this.name(key, name, x, flow.y, remove, null, path, List.of());
            this.screen.place(mob, x, flow.y + NAME);
        } else if (key.equals("name_color") || value.getAsString().matches("#[0-9a-fA-F]{6}")) {
            this.color(flow, path, key, name, TextColor.parseColor(value.getAsString()).result().map(TextColor::getValue).orElse(0xFFFFFF), write, remove);
        } else if (value.isBoolean()) {
            int width = Math.max(nameWidth, 60);
            int x = flow.take(width);
            this.name(key, name, x, flow.y, remove, null, path, List.of());
            this.screen.place(new Toggle(width, Component.translatable(value.getAsBoolean() ? "gui.yes" : "gui.no"), value.getAsBoolean(), on -> {
                write.accept(new JsonPrimitive(on));
                this.screen.layout();
            }), x, flow.y + NAME);
        } else if (path.equals(".tier") && Grid.table(this.screen.recipe) instanceof String now) {
            Component label = Component.translatable("kubejsige.table");
            UiButton table = this.tables(now, write);
            int x = flow.take(Math.max(this.nameWidth(label, remove, List.of()), table.getWidth()));
            this.name(key, label, x, flow.y, remove, null, path, List.of());
            this.screen.place(table, x, flow.y + NAME);
        } else if (value.isNumber()) {
            BigDecimal number = value.getAsBigDecimal();
            boolean decimal = value.getAsString().matches(".*[.eE].*");
            int width = Math.max(nameWidth, 82);
            int x = flow.take(width);
            this.name(key, name, x, flow.y, remove, null, path, List.of());
            this.screen.place(new NumberField(width, name, null, number.toPlainString(), decimal, number.signum() < 0 ? -1000000 : 0, 18,
                now -> write.accept(now != null ? new JsonPrimitive(now) : path.endsWith("[]") ? new JsonPrimitive(0) : null)), x, flow.y + NAME);
        } else if (this.type.equals(Build.FUSION) && path.equals(".techLevel")) {
            int width = Math.max(nameWidth, 110);
            int x = flow.take(width);
            this.name(key, name, x, flow.y, remove, null, path, List.of());
            UiButton level = new Dropdown(this.screen, Component.literal(Schema.words(value.getAsString())), true, () -> Build.INJECTORS.entrySet().stream()
                    .map(e -> this.word(e.getKey(), Schema.words(e.getKey()), e.getValue(), value.getAsString(), write)).toList());
            level.setWidth(width);
            this.screen.place(level, x, flow.y + NAME);
        } else {
            Set<String> words = this.samples.words(path);
            boolean choose = words.size() > 1;
            int width = Math.min(flow.room(), Math.max(nameWidth, Mth.clamp(Ui.font().width(value.getAsString()) + 18, 90, 200) + (choose ? 20 : 0)));
            int x = flow.take(width);
            this.name(key, name, x, flow.y, remove, null, path, List.of());
            Input input = new Input(null, width - (choose ? 20 : 0), name);
            input.setMaxLength(2000);
            input.setValue(value.getAsString());
            input.moveCursorToStart(false);
            input.setResponder(text -> write.accept(new JsonPrimitive(text)));
            this.screen.place(input, x, flow.y + NAME);
            if (choose) {
                Component label = Component.translatable("kubejsige.used_words");
                Supplier<List<Choice>> choices = () -> words.stream().map(word -> this.word(word, word, word, input.getValue(), write)).toList();
                this.screen.place(words.size() <= Dropdown.MOST ? new Dropdown(this.screen, label, false, choices)
                        : new UiButton(Style.PLAIN, Icon.DOWN, label, false, () -> new ChoiceModal(name, choices.get(), false).open()),
                        x + width - 18, flow.y + NAME);
            }
        }
    }

    private boolean isMob(String path) {
        return this.type.equals(Models.MOBS) && (path.equals(".entity") || path.startsWith(".variants"));
    }

    private void chooseMob(Consumer<JsonElement> then) {
        Mobs.choose(false, this.screen.id, this.screen.recipe, mob -> then.accept(new JsonPrimitive(mob)));
    }

    /** A sample of the color, how it is written and its three parts, which are below when there is no room beside. */
    private void color(Flow flow, String path, String key, Component name, int was, Consumer<JsonElement> write, @Nullable Runnable remove) {
        flow.end();
        int y = flow.y;
        this.name(key, name, flow.left, y, remove, null, path, List.of());
        int[] color = {was};
        IntConsumer set = now -> {
            color[0] = now;
            write.accept(new JsonPrimitive(Input.hex(now)));
        };
        this.screen.drawings.add((g, left, top, mouseX, mouseY) -> Ui.box(g, left + flow.left, top + y + NAME, 18, 18, 5, 0xFF000000 | color[0], Ui.LINE));
        Input hex = Input.hex(() -> color[0], set);
        this.screen.place(hex, flow.left + 22, y + NAME);
        boolean beside = flow.room() >= 290;
        int x = flow.left + (beside ? 22 + hex.getWidth() + 10 : 0);
        int width = Math.min(130, (flow.right - x - 16) / 3);
        for (Slider part : Slider.rgb(width, () -> color[0], now -> {
            set.accept(now);
            hex.setValue(Input.hex(now));
        })) {
            this.screen.place(part, x, beside ? y + 3 : y + ROW);
            x += width + 8;
        }
        flow.y += beside ? ROW : 2 * ROW - 3;
    }

    /** The choice of the table of Avaritia that makes the recipe. */
    private UiButton tables(String now, Consumer<JsonElement> write) {
        UiButton table = new Dropdown(this.screen, Component.literal(tableName(now)), true, () -> Grid.TABLES.stream().map(id -> this.word(id, tableName(id), id, now, chosen -> {
            if (Grid.need(this.screen.recipe) > Grid.size(id)) {
                this.screen.fail(Component.translatable("kubejsige.too_big"));
            } else {
                write.accept(new JsonPrimitive(Grid.TABLES.indexOf(id) + 1));
            }
        })).toList());
        table.setWidth(Math.max(table.getWidth(), 170)); // the same for each of them
        return table;
    }

    private static String tableName(String id) {
        return Ui.stack(id).getHoverName().getString() + " " + Grid.size(id) + "×" + Grid.size(id);
    }

    /** @param item what to show beside it, if there is such an item */
    private Choice word(String word, String name, String item, String now, Consumer<JsonElement> write) {
        ItemStack stack = ResourceLocation.tryParse(item) == null ? ItemStack.EMPTY
                : BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(item)).map(ItemStack::new).orElse(ItemStack.EMPTY);
        return new Choice(Component.literal(name), null, (g, left, top) -> {
            if (stack.isEmpty()) {
                Ui.icon(g, Icon.ARROW, left + 3, top + 3, 10, Ui.MUTED);
            } else {
                g.renderItem(stack, left, top);
            }
        }, () -> word.equals(now), () -> {
            write.accept(new JsonPrimitive(word));
            this.screen.layout();
        });
    }

    private void group(Flow flow, String path, String key, Component name, JsonObject object, @Nullable Runnable remove) {
        flow.end();
        boolean figure = this.type.equals(Models.MOBS) && path.equals(".display");
        Predicate<String> field = k -> !figure || !FIGURE.contains(k);
        List<String> more = this.samples.missing(path, object).stream().filter(field).toList();
        this.name(key, name, flow.left, flow.y, remove, object, path, more);
        flow.y = this.box(flow, flow.y + NAME, flow.right - 6, inner -> {
            if (figure) {
                this.figure(inner);
            }
            this.fields(inner, path, object, object.keySet().stream().filter(field).toList());
        }) + 4;
    }

    /** How big the mob of a data model is and where it stands, beside what it looks like. */
    private void figure(Flow flow) {
        JsonObject recipe = this.screen.recipe;
        int x = flow.left + Figure.SIZE + 8;
        int room = flow.right - x;
        this.screen.place(new Figure(recipe), flow.left, flow.y);
        UiButton fit = new UiButton(Style.PLAIN, Icon.SPARK, Component.translatable("kubejsige.fit"), true, () -> {
            Figure.fit(recipe);
            this.screen.changed("display");
        });
        fit.setTooltip(Tooltip.create(Component.translatable("kubejsige.fit_help")));
        this.screen.place(fit, flow.right - fit.getWidth(), flow.y + 5);
        this.screen.place(this.slider(recipe, room - fit.getWidth() - 8, "scale", 100, 1, Math.max(200, Math.round(Figure.number(recipe, "scale") * 100.0F))), x, flow.y);
        int third = (room - 16) / 3;
        for (String key : List.of("x_offset", "y_offset", "z_offset")) {
            this.screen.place(this.slider(recipe, third, key, 10, -50, 50), x, flow.y + ROW);
            x += third + 8;
        }
        flow.y += Figure.SIZE + 4;
    }

    private Slider slider(JsonObject recipe, int width, String key, int parts, int min, int max) {
        return new Slider(0, 0, width, "kubejsige.figure." + key, () -> Math.round(Figure.number(recipe, key) * parts), now -> {
            Figure.number(recipe, key, now / (double) parts);
            this.screen.changed("display");
        }, min, max, Ui.ACCENT) {
            @Override
            protected void updateMessage() {
                this.setMessage(Component.translatable("kubejsige.figure." + key, parts == 100 ? String.valueOf(this.number()) : String.valueOf(this.number() / (double) parts)));
            }
        };
    }

    private void list(Flow flow, String path, String key, Component name, JsonArray array, @Nullable Runnable remove) {
        flow.end();
        this.name(key, name, flow.left, flow.y, remove, null, path, List.of());
        String inside = path + "[]";
        JsonElement form = array.isEmpty() ? this.samples.example(inside) : array.get(array.size() - 1).deepCopy();
        int y = flow.y + NAME;
        if (form != null && !this.isMob(path) && Stream.concat(Stream.of(form), array.asList().stream()).allMatch(e -> Shape.of(key, e) != null && Shape.beside(e).isEmpty())) {
            int columns = Math.max(1, flow.room() / 22);
            for (int i = 0; i <= array.size(); i++) {
                int index = i;
                JsonElement value = i < array.size() ? array.get(i) : null;
                JsonElement like = value == null ? form : value;
                Slot slot = new Slot(Shape.of(key, like), name, value, like, value == null && this.screen.missing.contains(key), true, now -> this.put(key, array, index, now));
                slot.sweep = which -> {
                    array.asList().removeIf(which);
                    this.screen.changed(key);
                    this.screen.layout();
                };
                this.screen.place(slot, flow.left + i % columns * 22, y + i / columns * 22);
            }
            flow.y = y + (array.size() / columns + 1) * 22 + 2;
            return;
        }
        for (int i = 0; i < array.size(); i++) {
            int index = i;
            JsonElement value = array.get(i);
            this.screen.place(new Mini(Icon.CLOSE, "kubejsige.remove", () -> this.put(key, array, index, null)), flow.right - 13, y + 4);
            y = this.box(flow, y, flow.right - 16, inner -> {
                if (value.isJsonObject() && Shape.of(key, value) == null) {
                    this.fields(inner, inside, value.getAsJsonObject(), List.copyOf(value.getAsJsonObject().keySet()));
                } else {
                    this.value(inner, inside, key, Component.literal(index + 1 + "."), value, now -> array.set(index, now), false);
                }
            }) + 3;
        }
        if (form != null) {
            this.screen.place(new UiButton(Style.PLAIN, Icon.PLUS, Component.translatable("kubejsige.add"), true, () -> {
                if (this.isMob(path)) {
                    this.chooseMob(mob -> this.put(key, array, array.size(), mob));
                } else {
                    this.put(key, array, array.size(), form);
                }
            }), flow.left, y);
            y += 21;
        }
        flow.y = y + 2;
    }

    /** Changes one of a list, adds to its end, or takes one away when the value is null. */
    private void put(String key, JsonArray array, int index, @Nullable JsonElement value) {
        if (value == null) {
            array.remove(index);
        } else if (index == array.size()) {
            array.add(value);
        } else {
            array.set(index, value);
        }
        this.screen.changed(key);
        this.screen.layout();
    }

    /** What belongs together, with a line around it. */
    private int box(Flow flow, int y, int right, Consumer<Flow> fill) {
        int index = this.screen.drawings.size();
        Flow inner = new Flow(flow.left + 6, right, y + 5);
        fill.accept(inner);
        inner.end();
        int bottom = Math.max(inner.y, y + 18);
        this.screen.drawings.add(index, (g, x, top, mouseX, mouseY) -> Ui.box(g, x + flow.left, top + y, flow.room(), bottom - y, 5, Ui.RAISED, Ui.LINE));
        return bottom;
    }

    // ------------------------------------------------------------------ names and what can be done with a field

    private int nameWidth(Component name, @Nullable Runnable remove, List<String> more) {
        return Ui.font().width(name) + (more.isEmpty() ? 0 : Mini.SIZE + 1) + (remove == null ? 0 : Mini.SIZE + 1);
    }

    private void name(String key, Component name, int x, int y, @Nullable Runnable remove, @Nullable JsonObject object, String path, List<String> more) {
        this.screen.word(name, x, y, 200, this.screen.missing.contains(key) ? Ui.RED : Ui.MUTED, false);
        int at = x + Math.min(200, Ui.font().width(name)) + 2;
        if (!more.isEmpty()) {
            this.screen.place(new Mini(Icon.PLUS, "kubejsige.add_field", () -> this.add(path, object, more)), at, y - 1);
            at += Mini.SIZE + 1;
        }
        if (remove != null) {
            this.screen.place(new Mini(Icon.CLOSE, "kubejsige.remove_field", remove), at, y - 1);
        }
    }

    /** Offers what other recipes of the type have there, and puts it in as they have it. */
    private void add(String path, JsonObject object, List<String> keys) {
        new ChoiceModal(Component.translatable("kubejsige.add_field"), keys.stream().map(key -> {
            JsonElement example = this.samples.example(path + "." + key);
            String text = example.toString();
            return new Choice(EditScreen.fieldName(key), Component.literal(text.length() > 40 ? text.substring(0, 40) + "…" : text),
                (g, x, y) -> Ui.icon(g, Icon.PLUS, x + 3, y + 3, 10, Ui.MUTED), () -> false, () -> {
                    object.add(key, example);
                    this.screen.changed(key);
                    this.screen.layout();
                });
        }).toList(), false).open();
    }

    /** A button as small as the name it stands by. */
    private static final class Mini extends UiButton {
        static final int SIZE = 10;
        private final Icon icon;

        Mini(Icon icon, String label, Runnable action) {
            super(Style.QUIET, icon, Component.translatable(label), false, action);
            this.icon = icon;
            this.width = SIZE;
            this.height = SIZE;
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partial) {
            Ui.icon(g, this.icon, this.getX() + 1, this.getY() + 1, 8, !this.isHoveredOrFocused() ? Ui.tone(0xFF6F6590) : this.icon == Icon.CLOSE ? Ui.RED : Ui.TEXT);
        }
    }
}
