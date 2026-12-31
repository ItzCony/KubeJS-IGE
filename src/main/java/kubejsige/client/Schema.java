package kubejsige.client;

import com.google.gson.JsonObject;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Recipe;
import net.neoforged.fml.ModList;

/**
 * Which fields a type of recipe has. Types that are not here are laid out by {@link Loose}.
 *
 * @param icon the item that stands for the type, mostly where it is made
 */
record Schema(String icon, List<Field> fields) {
    /** ITEM is a result of one piece, RESULT one with a count. LOOSE is an item and FLUID a fluid in the form its mod has for it. */
    enum Kind { LOOSE, FLUID, GRID, LIST, INGREDIENT, ITEM, RESULT, ASPECTS, PRIMALS, INT, DECIMAL, TEXT, RESEARCH, FLAG, ENCHANTMENT, COMPONENTS }

    record Field(String key, Kind kind) {}

    static final Map<String, Schema> TYPES = new LinkedHashMap<>();
    /** What JEI calls the types of other mods and where it says they are made, by type. */
    static final Map<String, Component> TITLES = new HashMap<>();
    static final Map<String, ItemStack> STATIONS = new HashMap<>();
    /** The icons of the types in the game. */
    static final Map<String, ItemStack> ICONS = new HashMap<>();

    static {
        Field research = new Field("research", Kind.RESEARCH);
        Field group = new Field("group", Kind.TEXT);
        Field result = new Field("result", Kind.RESULT);
        Field grid = new Field("pattern", Kind.GRID);
        Field list = new Field("ingredients", Kind.LIST);
        Field aspects = new Field("aspects", Kind.ASPECTS);
        Field instability = new Field("instability", Kind.INT);
        Field central = new Field("central", Kind.INGREDIENT);
        Field components = new Field("components", Kind.LIST);
        Field crystals = new Field("crystals", Kind.PRIMALS);
        Field vis = new Field("vis", Kind.INT);
        Field keep = new Field("keep_components", Kind.FLAG);
        add("thaumcraft:arcane_shaped", "thaumcraft:arcane_workbench", grid, result, crystals, vis, research, group, keep);
        add("thaumcraft:arcane_shapeless", "thaumcraft:arcane_workbench", list, result, crystals, vis, research, group, keep);
        add("thaumcraft:crucible", "thaumcraft:crucible", new Field("catalyst", Kind.INGREDIENT), result, aspects, research, group);
        add("thaumcraft:infusion", "thaumcraft:infusion_matrix", central, components, result, aspects, instability, research);
        add("thaumcraft:infusion_upgrade", "thaumcraft:fortress_helm", central, components, new Field("adds", Kind.COMPONENTS), aspects, instability, research);
        add("thaumcraft:infusion_enchantment", "minecraft:enchanted_book", new Field("enchantment", Kind.ENCHANTMENT), central, components, aspects);
        add("thaumcraft:infusion_runic", "thaumcraft:ring_apprentice", central, components, new Field("charge", Kind.INT), research);
        add("thaumcraft:salis_mundus", "thaumcraft:salis_mundus");
        add("thaumcraft:triple_meat_treat", "thaumcraft:triple_meat_treat");
        add("minecraft:crafting_shaped", "minecraft:crafting_table", grid, result, group);
        add("minecraft:crafting_shapeless", "minecraft:crafting_table", list, result, group);
        for (var cooking : List.of(Map.entry("smelting", "furnace"), Map.entry("blasting", "blast_furnace"), Map.entry("smoking", "smoker"), Map.entry("campfire_cooking", "campfire"))) {
            add("minecraft:" + cooking.getKey(), "minecraft:" + cooking.getValue(), new Field("ingredient", Kind.INGREDIENT), new Field("result", Kind.ITEM),
                    new Field("experience", Kind.DECIMAL), new Field("cookingtime", Kind.INT), group);
        }
        add("minecraft:stonecutting", "minecraft:stonecutter", new Field("ingredient", Kind.INGREDIENT), result, group);
        add("minecraft:smithing_transform", "minecraft:smithing_table", new Field("template", Kind.INGREDIENT), new Field("base", Kind.INGREDIENT),
                new Field("addition", Kind.INGREDIENT), result);
    }

    private static void add(String type, String icon, Field... fields) {
        if (BuiltInRegistries.RECIPE_SERIALIZER.containsKey(ResourceLocation.parse(type))) { // not every mod is there
            TYPES.put(type, new Schema(icon, List.of(fields)));
        }
    }

    boolean has(String key) {
        return this.fields.stream().anyMatch(f -> f.key().equals(key));
    }

    /** The icon of a type: its workstation if anybody knows it, otherwise what the recipe makes. */
    static ItemStack findIcon(String type, Recipe<?> recipe, ItemStack made) {
        if (TYPES.containsKey(type)) {
            return Ui.stack(TYPES.get(type).icon());
        }
        if (STATIONS.containsKey(type)) {
            return STATIONS.get(type);
        }
        ItemStack named = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(type)).map(ItemStack::new).orElse(ItemStack.EMPTY);
        ItemStack station = named.isEmpty() ? recipe.getToastSymbol() : named;
        return station.isEmpty() || station.is(Items.CRAFTING_TABLE) ? made : station;
    }

    static ItemStack icon(String type) {
        ItemStack icon = TYPES.containsKey(type) ? Ui.stack(TYPES.get(type).icon()) : ICONS.getOrDefault(type, ItemStack.EMPTY);
        return icon.isEmpty() ? Ui.stack("minecraft:paper") : icon;
    }

    static Component name(String type) {
        Component title = TYPES.containsKey(type) ? null : TITLES.get(type);
        return title != null ? title : Component.translatableWithFallback("kubejsige.type." + type.replace(':', '.'), words(type.substring(type.indexOf(':') + 1)));
    }

    static String modOf(String type) {
        return type.substring(0, Math.max(0, type.indexOf(':')));
    }

    static String modName(String mod) {
        return ModList.get().getModContainerById(mod).map(m -> m.getModInfo().getDisplayName()).orElse(words(mod));
    }

    /** {@code processing_time} and {@code processingTime} as Processing time. */
    static String words(String key) {
        String text = key.replaceFirst("^raw:", "").replaceAll("([a-z])([A-Z])", "$1 $2").replaceAll("[_/.]+", " ").trim().toLowerCase(Locale.ROOT);
        return text.isEmpty() ? key : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    /** An empty recipe of the type. */
    static JsonObject fresh(String type) {
        JsonObject json = new JsonObject();
        json.addProperty("type", type);
        if (type.equals("thaumcraft:infusion_enchantment")) {
            json.addProperty("enchantment", "collector");
        }
        return json;
    }
}
