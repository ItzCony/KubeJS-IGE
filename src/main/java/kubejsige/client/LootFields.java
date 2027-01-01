package kubejsige.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import kubejsige.Drops;
import kubejsige.client.Loose.Flow;
import kubejsige.client.Loose.Mini;
import kubejsige.client.Pool.Chance;
import kubejsige.client.Pool.Extra;
import kubejsige.client.Pool.Range;
import kubejsige.client.Schema.Kind;
import kubejsige.client.Ui.Icon;
import kubejsige.client.UiButton.Style;

/**
 * Lays out what a mob drops: a card for each pool, which drops one of the things in it.
 * shortcut: functions of the whole table are only in the JSON, show them when a mob has some
 */
final class LootFields {
    private static final int NUMBER = 54;
    private final EditScreen screen;

    LootFields(EditScreen screen) {
        this.screen = screen;
    }

    /** @return where it ends */
    int draw(int y) {
        List<JsonObject> pools = Pool.list(this.screen.recipe, "pools");
        if (pools.isEmpty()) {
            this.screen.card(this.screen.drawings.size(), y, 40, false);
            this.screen.word(Component.translatable("kubejsige.drops_nothing"), this.screen.width() / 2, y + 16, this.screen.width() - 16, Ui.MUTED, true);
            y += 40 + EditScreen.GAP;
        }
        for (JsonObject pool : pools) {
            y = this.pool(new Pool(pool), y);
        }
        this.screen.place(new UiButton(Style.PLAIN, Icon.PLUS, Component.translatable("kubejsige.add_drop"), true, () -> this.pick(item -> {
            JsonObject pool = new JsonObject();
            pool.addProperty("rolls", 1);
            new Pool(pool).add(Pool.entry(item));
            Pool.put(this.screen.recipe, "pools", -1, pool);
        })), 0, y);
        return y + 18 + EditScreen.GAP;
    }

    private int pool(Pool pool, int y) {
        int index = this.screen.drawings.size();
        int right = this.screen.width() - 8;
        List<JsonObject> entries = pool.entries();
        Flow flow = new Flow(8, right - Mini.SIZE - 4, y + 7);
        boolean one = entries.size() == 1;
        if (one) {
            this.entry(pool, entries.getFirst(), nameWidth(entries), flow);
        }
        Range rolls = pool.rolls();
        if (rolls != null && !(one && rolls.isOne())) {
            this.range(flow, "drop_rolls", rolls, pool::rolls);
        }
        Chance chance = pool.chance();
        if (chance != null) {
            BigDecimal[] typed = {chance.part(), chance.bonus()};
            for (int i = 0; i < 2; i++) {
                int at = i;
                String key = i == 0 ? "drop_chance" : "drop_chance_looting";
                int x = this.field(flow, key, NUMBER + 8);
                this.screen.place(new NumberField(NUMBER + 8, EditScreen.fieldName(key), null, text(typed[i].movePointRight(2)), true, 0, 3, number -> {
                    typed[at] = number == null ? BigDecimal.ZERO : number.movePointLeft(2);
                    pool.chance(new Chance(typed[0], typed[1], chance.shift()));
                    this.screen.changed("pools");
                }).step(BigDecimal.ONE), x, flow.y + Loose.NAME);
            }
        }
        flow.end();
        Component only = Component.translatable("kubejsige.drop_player");
        int width = Ui.font().width(only) + 28;
        this.screen.place(new Toggle(width, only, pool.player(), on -> {
            pool.player(on);
            this.screen.changed("pools");
        }), 8, flow.y);
        UiButton or = new UiButton(Style.PLAIN, Icon.PLUS, Component.translatable("kubejsige.or_drop"), true, () -> this.pick(item -> pool.add(Pool.entry(item))));
        or.setTooltip(Tooltip.create(Component.translatable("kubejsige.or_drop_help")));
        boolean beside = 8 + width + 12 + or.getWidth() <= right;
        this.screen.place(or, beside ? 8 + width + 12 : 8, flow.y + (beside ? 0 : 20));
        flow.y += beside ? 23 : 43;
        if (one) {
            this.extras(pool, entries.getFirst(), flow);
            this.screen.place(new Mini(Icon.CLOSE, "kubejsige.remove", () -> this.remove(pool, entries.getFirst())), right - Mini.SIZE + 2, y + 5);
        } else {
            for (JsonObject entry : entries) {
                int box = this.screen.drawings.size();
                int top = flow.y;
                Flow inner = new Flow(14, right - Mini.SIZE - 10, top + 5);
                this.entry(pool, entry, nameWidth(entries), inner);
                inner.end();
                this.extras(pool, entry, inner);
                this.screen.place(new Mini(Icon.CLOSE, "kubejsige.remove", () -> this.remove(pool, entry)), right - Mini.SIZE - 4, top + 4);
                int height = inner.y - top;
                this.screen.drawings.add(box, (g, left, above, mouseX, mouseY) -> Ui.box(g, left + 8, above + top, right - 8, height, 5, Ui.RAISED, Ui.LINE));
                flow.y = inner.y + 4;
            }
        }
        this.extras(pool, pool.json(), flow);
        this.screen.card(index, y, flow.y - y + 2, false);
        return flow.y + 2 + EditScreen.GAP;
    }

    private static Component name(JsonObject item) {
        List<ItemStack> stacks = Json.stacks(item, false);
        return item.has("tag") || stacks.isEmpty() ? Component.literal(String.join(" ", Json.names(item))) : stacks.getFirst().getHoverName();
    }

    /** The same for all of a pool, so that their fields stand under each other. */
    private static int nameWidth(List<JsonObject> entries) {
        return Math.clamp(entries.stream().filter(Pool::hasSlot).mapToInt(entry -> Ui.font().width(name(Pool.item(entry)))).max().orElse(0), 20, 76);
    }

    /** What drops and how many of it; among more of them also how often it is this one. */
    private void entry(Pool pool, JsonObject entry, int width, Flow flow) {
        if (Pool.hasSlot(entry)) {
            JsonObject item = Pool.item(entry);
            Component name = name(item);
            int x = flow.take(width);
            this.screen.word(name, x, flow.y, width, Ui.TEXT, false);
            this.screen.place(new Slot(Kind.INGREDIENT, -1, name, item, false, value -> this.put(pool, entry, value)), x, flow.y + Loose.NAME - 1);
            Range count = Pool.count(entry);
            if (count != null) {
                this.range(flow, "drop_count", count, range -> Pool.count(entry, range));
            }
            BigDecimal looting = Pool.looting(entry);
            if (looting != null) {
                this.screen.place(new NumberField(NUMBER, EditScreen.fieldName("drop_looting"), null, text(looting), false, 0, 3, number -> {
                    Pool.looting(entry, number == null ? BigDecimal.ZERO : number);
                    this.screen.changed("pools");
                }), this.field(flow, "drop_looting", NUMBER), flow.y + Loose.NAME);
            }
        } else {
            String type = Pool.path(entry, "type");
            Component name = Component.translatableWithFallback("kubejsige.loot." + type, Schema.words(type.substring(type.indexOf(':') + 1)), entry.has("value") && entry.get("value").isJsonPrimitive() ? Drops.name(entry.get("value").getAsString()) : "");
            int room = Math.min(Ui.font().width(name), flow.room());
            this.screen.word(name, flow.take(room), flow.y + Loose.NAME + 5, room, Ui.TEXT, false);
        }
        if (pool.entries().size() > 1) {
            int x = this.field(flow, "weight", NUMBER + 44);
            this.screen.place(new NumberField(NUMBER, EditScreen.fieldName("weight"), null, text(Pool.weight(entry)), false, 1, 4, number -> {
                Pool.weight(entry, number == null ? BigDecimal.ONE : number);
                this.screen.changed("pools");
            }), x, flow.y + Loose.NAME);
            int y = flow.y + Loose.NAME + 5;
            this.screen.drawings.add((g, left, top, mouseX, mouseY) -> // the others change it too
                    Ui.text(g, Component.literal("= " + text(BigDecimal.valueOf(pool.share(entry) * 100.0).setScale(1, RoundingMode.HALF_UP)) + " %"), left + x + NUMBER + 5, top + y, Ui.MUTED));
        }
    }

    /** What has no field, with the JSON of it under the mouse. */
    private void extras(Pool pool, JsonObject of, Flow flow) {
        List<Extra> extras = pool.extras(of);
        int x = flow.left;
        for (Extra extra : extras) {
            String type = extra.name();
            Component name = Component.translatableWithFallback("kubejsige.loot." + type.replace(':', '.'), Schema.words(type.substring(type.indexOf(':') + 1)));
            int width = Math.min(Ui.font().width(name) + Mini.SIZE + 10, flow.room());
            if (x > flow.left && x + width > flow.left + flow.room()) {
                x = flow.left;
                flow.y += 18;
            }
            int at = x;
            int y = flow.y;
            List<Component> json = Arrays.stream(EditScreen.GSON.toJson(extra.what()).split("\n")).limit(24).<Component>map(line -> Component.literal(line).withStyle(ChatFormatting.GRAY)).toList();
            this.screen.drawings.add((g, left, top, mouseX, mouseY) -> {
                Ui.box(g, left + at, top + y, width, 15, 5, Ui.FIELD, Ui.LINE);
                Ui.text(g, name, left + at + 5, top + y + 4, width - Mini.SIZE - 8, Ui.MUTED);
                if (Ui.inside(mouseX, mouseY, left + at, top + y, width - Mini.SIZE - 3, 15)) {
                    Ui.tooltip(json);
                }
            });
            this.screen.place(new Mini(Icon.CLOSE, "kubejsige.remove_field", () -> {
                extra.remove();
                this.changed();
            }), x + width - Mini.SIZE - 2, y + 3);
            x += width + 4;
        }
        flow.y += extras.isEmpty() ? 0 : 20;
    }

    // ---------------------------------------------------------------- fields

    /** @return where the field goes, under its name */
    private int field(Flow flow, String key, int width) {
        int room = Math.max(width, Ui.font().width(EditScreen.fieldName(key)) + 12);
        int x = flow.take(room);
        this.screen.label(key, x, flow.y, room);
        return x;
    }

    /** From and to. When they are typed the other way round, they are taken so. */
    private void range(Flow flow, String key, Range now, Consumer<Range> set) {
        int x = this.field(flow, key, 2 * NUMBER + 12);
        BigDecimal[] typed = {now.min(), now.max()};
        boolean decimal = Arrays.stream(typed).anyMatch(number -> number.stripTrailingZeros().scale() > 0);
        for (int i = 0; i < 2; i++) {
            int at = i;
            this.screen.place(new NumberField(NUMBER, EditScreen.fieldName(key), null, text(typed[i]), decimal, Math.min(0, now.min().intValue()), 3, number -> {
                typed[at] = number == null ? BigDecimal.ZERO : number;
                set.accept(new Range(typed[0].min(typed[1]), typed[0].max(typed[1])));
                this.screen.changed("pools");
            }), x + i * (NUMBER + 12), flow.y + Loose.NAME);
        }
        this.screen.word(Component.literal("–"), x + NUMBER + 3, flow.y + Loose.NAME + 5, 8, Ui.MUTED, false);
    }

    private static String text(BigDecimal number) {
        BigDecimal round = number.setScale(4, RoundingMode.HALF_UP);
        return round.signum() == 0 ? "0" : round.stripTrailingZeros().toPlainString();
    }

    // ---------------------------------------------------------------- changes

    private void pick(Consumer<JsonObject> then) {
        new PickScreen(Component.translatable("kubejsige.add_drop"), (stack, more) -> this.add(then, Json.ingredient(stack)), (tag, more) -> this.add(then, tag), null).open();
    }

    private void add(Consumer<JsonObject> then, JsonElement item) {
        then.accept(item.getAsJsonObject());
        this.changed();
    }

    /** @param value null when the slot is cleared, and a list when something is added to what is in it */
    private void put(Pool pool, JsonObject entry, JsonElement value) {
        JsonArray more = value instanceof JsonArray list ? list : value instanceof JsonObject object && object.get("children") instanceof JsonArray list ? list : null;
        if (value == null) {
            this.remove(pool, entry);
            return;
        } else if (more != null) {
            pool.add(Pool.entry(more.get(more.size() - 1).getAsJsonObject()));
        } else {
            Pool.item(entry, value.getAsJsonObject());
        }
        this.changed();
    }

    private void remove(Pool pool, JsonObject entry) {
        pool.remove(entry);
        if (pool.entries().isEmpty()) {
            Pool.take(this.screen.recipe, "pools", one -> one == pool.json());
        }
        this.changed();
    }

    private void changed() {
        this.screen.changed("pools");
        this.screen.layout();
    }
}
