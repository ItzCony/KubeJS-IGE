package kubejsige.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

/**
 * One pool of a loot table as its fields show it: what can drop, how many of it and how often. What is written in
 * another way than the game does it has no field (null here) and stays as it is, see {@link #extras}.
 *
 * @param json the pool, which all changes go into
 */
public record Pool(JsonObject json) {
    private static final String COUNT = "set_count";
    private static final String MORE = "enchanted_count_increase";
    private static final String PLAYER = "killed_by_player";
    private static final String CHANCE = "random_chance";
    private static final String CHANCE_MORE = "random_chance_with_enchanted_bonus";
    private static final String LOOTING = "looting";
    private static final String COMPONENTS = "set_components";
    private static final String POTION = "set_potion";

    /** From and to, both included. */
    public record Range(BigDecimal min, BigDecimal max) {
        public static final Range ONE = new Range(BigDecimal.ONE, BigDecimal.ONE);

        public boolean isOne() {
            return this.min.compareTo(BigDecimal.ONE) == 0 && this.max.compareTo(BigDecimal.ONE) == 0;
        }
    }

    /**
     * @param part  from 0 to 1
     * @param bonus what each level of Looting adds to it
     * @param shift how much more than that the first level adds, as no mob of the game has it
     */
    public record Chance(BigDecimal part, BigDecimal bonus, BigDecimal shift) {}

    /** A function or a condition without a field. */
    public record Extra(JsonObject of, String list, JsonObject what) {
        public String name() {
            return path(this.what, this.list.equals("functions") ? "function" : "condition");
        }

        public void remove() {
            take(this.of, this.list, one -> one == this.what);
        }
    }

    // ---------------------------------------------------------------- what can drop

    public List<JsonObject> entries() {
        return list(this.json, "entries");
    }

    /** Whether the entry is of an item or of a tag, so that it has a slot. */
    public static boolean hasSlot(JsonObject entry) {
        return Set.of("item", "tag").contains(path(entry, "type"));
    }

    /** @return the ingredient that stands for what drops */
    public static JsonObject item(JsonObject entry) {
        JsonObject item = new JsonObject();
        if (path(entry, "type").equals("tag")) {
            item.add("tag", entry.get("name"));
            return item;
        }
        JsonObject components = new JsonObject();
        for (JsonObject function : list(entry, "functions")) {
            if (path(function, "function").equals(COMPONENTS) && function.get("components") instanceof JsonObject more) {
                more.entrySet().stream().filter(e -> !e.getKey().startsWith("!")).forEach(e -> components.add(e.getKey(), e.getValue()));
            } else if (path(function, "function").equals(POTION)) {
                components.add("minecraft:potion_contents", function.get("id"));
            }
        }
        if (components.isEmpty()) {
            item.add("item", entry.get("name"));
        } else {
            item.addProperty("type", "neoforge:components");
            item.add("items", entry.get("name"));
            item.add("components", components);
        }
        return item;
    }

    /** Puts another item in, which drops as often and as many as the one before. */
    public static void item(JsonObject entry, JsonObject ingredient) {
        boolean tag = ingredient.has("tag");
        entry.addProperty("type", tag ? "minecraft:tag" : "minecraft:item");
        entry.add("name", ingredient.get(tag ? "tag" : ingredient.has("item") ? "item" : "items"));
        entry.remove("expand");
        if (tag) {
            entry.addProperty("expand", true); // one of its items, and not all
        }
        take(entry, "functions", f -> Set.of(COMPONENTS, POTION).contains(path(f, "function")));
        if (ingredient.has("components")) {
            JsonObject function = function(COMPONENTS);
            function.add("components", ingredient.get("components"));
            put(entry, "functions", -1, function);
        }
    }

    public static JsonObject entry(JsonObject ingredient) {
        JsonObject entry = new JsonObject();
        item(entry, ingredient);
        return entry;
    }

    public void add(JsonObject entry) {
        put(this.json, "entries", -1, entry);
    }

    public void remove(JsonObject entry) {
        take(this.json, "entries", one -> one == entry);
    }

    // ---------------------------------------------------------------- how many

    @Nullable
    public static Range count(JsonObject entry) {
        List<JsonObject> found = all(entry, "functions", "function", COUNT);
        if (found.isEmpty()) {
            return Range.ONE;
        }
        JsonObject first = found.getFirst();
        return found.size() > 1 || first.has("conditions") || first.has("add") && first.get("add").getAsBoolean() ? null : range(first.get("count"));
    }

    public static void count(JsonObject entry, Range count) {
        List<JsonObject> found = all(entry, "functions", "function", COUNT);
        if (count.isOne()) {
            take(entry, "functions", found::contains);
        } else if (found.isEmpty()) {
            JsonObject function = function(COUNT);
            function.add("count", json(count));
            put(entry, "functions", 0, function);
        } else {
            found.getFirst().add("count", json(count));
        }
    }

    /** How many more at most for each level of Looting. */
    @Nullable
    public static BigDecimal looting(JsonObject entry) {
        List<JsonObject> found = all(entry, "functions", "function", MORE);
        if (found.isEmpty()) {
            return BigDecimal.ZERO;
        }
        JsonObject first = found.getFirst();
        Range range = range(first.get("count"));
        return found.size() > 1 || first.has("conditions") || !path(first, "enchantment").equals(LOOTING) || range == null ? null : range.max();
    }

    public static void looting(JsonObject entry, BigDecimal most) {
        List<JsonObject> found = all(entry, "functions", "function", MORE);
        if (most.signum() <= 0) {
            take(entry, "functions", found::contains);
        } else if (found.isEmpty()) {
            JsonObject function = function(MORE);
            function.addProperty("enchantment", "minecraft:" + LOOTING);
            function.add("count", json(new Range(BigDecimal.ZERO, most)));
            put(entry, "functions", all(entry, "functions", "function", COUNT).isEmpty() ? 0 : 1, function);
        } else {
            Range before = range(found.getFirst().get("count"));
            boolean always = before != null && before.min().signum() > 0 && before.min().compareTo(before.max()) == 0;
            found.getFirst().add("count", json(new Range(always ? most : before == null ? BigDecimal.ZERO : before.min().min(most), most)));
        }
    }

    // ---------------------------------------------------------------- how often

    @Nullable
    public Range rolls() {
        return this.json.has("rolls") ? range(this.json.get("rolls")) : Range.ONE;
    }

    public void rolls(Range rolls) {
        this.json.add("rolls", json(rolls));
    }

    public static BigDecimal weight(JsonObject entry) {
        return entry.has("weight") ? entry.get("weight").getAsBigDecimal() : BigDecimal.ONE;
    }

    public static void weight(JsonObject entry, BigDecimal weight) {
        if (weight.compareTo(BigDecimal.ONE) == 0) {
            entry.remove("weight");
        } else {
            entry.addProperty("weight", weight);
        }
    }

    /** How much of a roll is for the entry, from 0 to 1. */
    public double share(JsonObject entry) {
        double all = this.entries().stream().mapToDouble(e -> weight(e).doubleValue()).sum();
        return all <= 0.0 ? 0.0 : weight(entry).doubleValue() / all;
    }

    @Nullable
    public Chance chance() {
        List<Extra> found = this.conditions(CHANCE, CHANCE_MORE);
        if (found.isEmpty()) {
            return new Chance(BigDecimal.ONE, BigDecimal.ZERO, BigDecimal.ZERO);
        }
        JsonObject first = found.getFirst().what();
        if (found.size() > 1) {
            return null;
        } else if (path(first, "condition").equals(CHANCE)) {
            BigDecimal part = number(first.get("chance"));
            return part == null ? null : new Chance(part, BigDecimal.ZERO, BigDecimal.ZERO);
        }
        BigDecimal part = number(first.get("unenchanted_chance"));
        if (part == null || !path(first, "enchantment").equals(LOOTING) || !(first.get("enchanted_chance") instanceof JsonObject more) || !path(more, "type").equals("linear")) {
            return null;
        }
        BigDecimal base = number(more.get("base"));
        BigDecimal bonus = number(more.get("per_level_above_first"));
        return base == null || bonus == null ? null : new Chance(part, bonus, base.subtract(part).subtract(bonus));
    }

    public void chance(Chance chance) {
        List<Extra> found = this.conditions(CHANCE, CHANCE_MORE);
        JsonObject condition = new JsonObject();
        if (chance.part().compareTo(BigDecimal.ONE) >= 0) {
            found.forEach(Extra::remove);
            return;
        } else if (chance.bonus().signum() == 0) {
            condition.addProperty("condition", "minecraft:" + CHANCE);
            condition.addProperty("chance", chance.part());
        } else {
            JsonObject more = new JsonObject();
            more.addProperty("type", "minecraft:linear");
            more.addProperty("base", chance.part().add(chance.bonus()).add(chance.shift()));
            more.addProperty("per_level_above_first", chance.bonus());
            condition.addProperty("condition", "minecraft:" + CHANCE_MORE);
            condition.addProperty("unenchanted_chance", chance.part());
            condition.add("enchanted_chance", more);
            condition.addProperty("enchantment", "minecraft:" + LOOTING);
        }
        if (found.isEmpty()) {
            put(this.json, "conditions", -1, condition);
        } else {
            JsonObject what = found.getFirst().what();
            List.copyOf(what.keySet()).forEach(what::remove);
            condition.entrySet().forEach(e -> what.add(e.getKey(), e.getValue()));
        }
    }

    /** Whether it drops only when a player has killed the mob. */
    public boolean player() {
        return !this.conditions(PLAYER).isEmpty();
    }

    public void player(boolean only) {
        this.conditions(PLAYER).forEach(Extra::remove);
        if (only) {
            JsonObject condition = new JsonObject();
            condition.addProperty("condition", "minecraft:" + PLAYER);
            put(this.json, "conditions", 0, condition);
        }
    }

    /** Those of the pool, and of the only entry, where they mean the same. */
    private List<Extra> conditions(String... names) {
        List<Extra> found = new ArrayList<>();
        for (JsonObject of : this.entries().size() == 1 ? List.of(this.json, this.entries().getFirst()) : List.of(this.json)) {
            all(of, "conditions", "condition", names).forEach(one -> found.add(new Extra(of, "conditions", one)));
        }
        return found;
    }

    // ---------------------------------------------------------------- the rest

    /** @param of an entry, or the pool itself */
    public List<Extra> extras(JsonObject of) {
        List<Extra> extras = new ArrayList<>();
        list(of, "functions").forEach(one -> extras.add(new Extra(of, "functions", one)));
        list(of, "conditions").forEach(one -> extras.add(new Extra(of, "conditions", one)));
        List<JsonObject> shown = new ArrayList<>();
        this.conditions(PLAYER).forEach(one -> shown.add(one.what()));
        if (this.chance() != null) {
            this.conditions(CHANCE, CHANCE_MORE).forEach(one -> shown.add(one.what()));
        }
        if (of != this.json && hasSlot(of)) {
            shown.addAll(all(of, "functions", "function", COMPONENTS, POTION));
            if (count(of) != null) {
                shown.addAll(all(of, "functions", "function", COUNT));
            }
            if (looting(of) != null) {
                shown.addAll(all(of, "functions", "function", MORE));
            }
        }
        extras.removeIf(extra -> shown.stream().anyMatch(one -> one == extra.what()));
        return extras;
    }

    // ---------------------------------------------------------------- JSON

    /** @return the last part of a name, as the game lets its own be written without the first one; empty when there is none */
    static String path(JsonObject of, String key) {
        ResourceLocation name = of.get(key) instanceof JsonPrimitive text ? ResourceLocation.tryParse(text.getAsString()) : null;
        return name == null ? "" : name.getNamespace().equals("minecraft") ? name.getPath() : name.toString();
    }

    public static List<JsonObject> list(JsonObject of, String key) {
        return of.get(key) instanceof JsonArray array ? array.asList().stream().filter(JsonElement::isJsonObject).map(JsonElement::getAsJsonObject).toList() : List.of();
    }

    private static List<JsonObject> all(JsonObject of, String list, String key, String... names) {
        return list(of, list).stream().filter(one -> List.of(names).contains(path(one, key))).toList();
    }

    /** @param at the place in the list, -1 for its end */
    static void put(JsonObject of, String list, int at, JsonObject one) {
        JsonArray array = of.get(list) instanceof JsonArray old ? old : new JsonArray();
        List<JsonElement> all = array.asList();
        all.add(at < 0 ? all.size() : Math.min(at, all.size()), one);
        of.add(list, array);
    }

    static void take(JsonObject of, String list, Predicate<JsonObject> which) {
        if (of.get(list) instanceof JsonArray array) {
            array.asList().removeIf(one -> one instanceof JsonObject object && which.test(object));
            if (array.isEmpty() && !list.equals("entries")) { // the game wants these
                of.remove(list);
            }
        }
    }

    private static JsonObject function(String name) {
        JsonObject function = new JsonObject();
        function.addProperty("function", "minecraft:" + name);
        return function;
    }

    @Nullable
    private static BigDecimal number(@Nullable JsonElement of) {
        return of instanceof JsonPrimitive number && number.isNumber() ? number.getAsBigDecimal() : null;
    }

    @Nullable
    private static Range range(@Nullable JsonElement of) {
        BigDecimal number = number(of);
        if (number != null) {
            return new Range(number, number);
        }
        if (!(of instanceof JsonObject object)) {
            return null;
        }
        if (path(object, "type").equals("constant")) {
            return range(number(object.get("value")) == null ? null : object.get("value"));
        } else if (object.has("type") && !path(object, "type").equals("uniform")) {
            return null;
        }
        BigDecimal min = number(object.get("min"));
        BigDecimal max = number(object.get("max"));
        return min == null || max == null ? null : new Range(min, max);
    }

    private static JsonElement json(Range range) {
        if (range.min().compareTo(range.max()) == 0) {
            return new JsonPrimitive(range.min());
        }
        JsonObject json = new JsonObject();
        json.addProperty("type", "minecraft:uniform");
        json.addProperty("min", range.min());
        json.addProperty("max", range.max());
        return json;
    }
}
