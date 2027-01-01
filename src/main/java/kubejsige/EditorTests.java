package kubejsige;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.mojang.serialization.JsonOps;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.storage.loot.LootTable;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import kubejsige.Script.Change;
import kubejsige.client.Grid;
import kubejsige.client.Pool;
import kubejsige.client.Shape;

@GameTestHolder(KubeJsIge.MODID)
@PrefixGameTestTemplate(false)
public final class EditorTests {
    /** Every recipe of Thaumcraft can be written into the script and comes back the same. */
    @GameTest(template = "empty")
    public static void scriptKeepsRecipes(GameTestHelper helper) {
        var registries = helper.getLevel().registryAccess();
        Map<ResourceLocation, Change> changes = new LinkedHashMap<>();
        for (RecipeHolder<?> holder : helper.getLevel().getRecipeManager().getRecipes()) {
            if (holder.id().getNamespace().equals("thaumcraft")) {
                changes.put(holder.id(), new Change(changes.size() % 2 == 0, ServerSide.encode(registries, holder.value())));
            }
        }
        changes.put(ResourceLocation.parse("minecraft:chest"), new Change(true, null));
        JsonObject odd = new JsonObject();
        odd.addProperty("group", "a'b\"\\\n  }).id('thaumcraft:trap')\n\u2028</script>");
        changes.put(ResourceLocation.parse("kubejs:odd"), new Change(false, odd));
        changes.put(ResourceLocation.parse("hostilenetworks:data_models/pig"), new Change(true, null));
        changes.put(ResourceLocation.parse("hostilenetworks:data_models/thermal/blizz"), new Change(true, odd));
        changes.put(ResourceLocation.parse("kubejs:data_models/blaze"), new Change(false, odd));
        changes.put(ResourceLocation.parse("minecraft:loot_table/entities/pig"), new Change(true, null));
        changes.put(ResourceLocation.parse("minecraft:loot_table/entities/sheep/white"), new Change(true, odd));
        changes.put(ResourceLocation.parse("minecraft:loot_table/entities/allay"), new Change(false, odd));
        helper.assertTrue(changes.size() > 300, "recipes: " + changes.size());

        Set<ResourceLocation> hidden = Set.of(ResourceLocation.parse("thaumcraft:alumentum"), ResourceLocation.parse("minecraft:stone"));
        ResourceLocation ingots = ResourceLocation.parse("c:ingots");
        ResourceLocation own = ResourceLocation.parse("kubejs:a/b");
        var tags = Map.of(ResourceLocation.parse("minecraft:iron_ingot"), Map.of(ingots, false, own, true), ResourceLocation.parse("minecraft:apple"), Map.of(own, false),
                ResourceLocation.parse("minecraft:gold_ingot"), Map.of(ingots, false), ResourceLocation.parse("thaumcraft:alumentum"), Map.of(own, false, ingots, true));
        var blockTags = Map.of(ResourceLocation.parse("minecraft:wall_torch"), Map.of(own, true), ResourceLocation.parse("minecraft:stone"), Map.of(ingots, false));
        String text = Script.text(new Script.Content(changes, hidden, tags, blockTags));
        helper.assertTrue(Script.parse(text).hidden().equals(hidden), "hidden items");
        helper.assertTrue(Script.parse(text).tags().equals(tags) && Script.parse(text).blockTags().equals(blockTags), "tags");
        Map<ResourceLocation, Change> read = Script.parse(text).changes();
        changes.forEach((id, change) -> helper.assertTrue(!Script.isFile(id) || change.equals(read.get(id)), "file " + id));
        helper.assertTrue(Script.text(Script.parse(text)).equals(text) && read.keySet().equals(changes.keySet()), "the script reads as it was written");
        read.forEach((id, change) -> {
            helper.assertTrue(change.replaces() == changes.get(id).replaces(), id + " replaces");
            if (change.json() != null && change.json().has("type")) {
                JsonObject again = ServerSide.encode(registries, ServerSide.parse(registries, change.json()));
                String type = BuiltInRegistries.RECIPE_SERIALIZER.getKey(ServerSide.parse(registries, change.json()).getSerializer()).toString();
                helper.assertTrue(again.toString().equals(changes.get(id).json().toString()), id + " of " + type + " is " + again);
            }
        });
        helper.assertTrue(read.get(ResourceLocation.parse("kubejs:odd")).json().equals(odd), "odd text");
        helper.succeed();
    }

    /** What other scripts do with tags is found where they do it, and only there. */
    @GameTest(template = "empty")
    public static void scriptsAreRead(GameTestHelper helper) {
        String script = """
                // event.add('c:ingots', 'minecraft:iron_ingot')
                /* ServerEvents.tags('item', event => { event.add('c:ingots', 'minecraft:iron_ingot') }) */
                console.log("event.add('c:ingots', 'minecraft:iron_ingot')", 6 / 2 / 1)
                ServerEvents.recipes(event => { event.add('c:ingots', 'minecraft:iron_ingot') })
                ServerEvents.tags('item', event => {
                  event.add('c:ingots', 'minecraft:iron_ingot') // line 6
                  event.add('c:ingots', [
                    'gold_ingot', /copper_i.*t$/])
                  event.get('c:gems').add('minecraft:coal').remove('minecraft:diamond')
                  for (const m of ['x', 'y']) event.add('c:rods', `kubejs:${m}_rod`)
                  event.add('c:all', '#c:ingots')
                  event.add('c:mods', '@thaumcraft')
                  event.removeAll('c:gone')
                  event.removeAllTagsFrom('minecraft:apple')
                  const tag = event.get('c:late')
                  tag.add('minecraft:clay_ball')
                })
                ServerEvents.tags('minecraft:block', event => { event.add('c:ingots', 'minecraft:stone') })
                """;
        String startup = "StartupEvents.registry('block', e => {\n  e.create('ore').hardness(2).tagBlock('c:ores')\n  e.create('other').tag('c:ores')\n})";
        List<Scripts.Call> calls = Scripts.calls(Map.of("server_scripts/a.js", script, "server_scripts/mode.js", "// packmode: expert\n" + script, "server_scripts/off.js", "// ignored: true\n" + script,
                "server_scripts/mod.js", "// requires: no_such_mod\n" + script, "startup_scripts/b.js", startup), "normal");
        found(helper, calls, "item", "minecraft:iron_ingot", "c:ingots", true, 6);
        found(helper, calls, "item", "minecraft:gold_ingot", "c:ingots", true, 7);
        found(helper, calls, "item", "minecraft:copper_ingot", "c:ingots", true, 7);
        found(helper, calls, "item", "minecraft:copper_block", "c:ingots", true);
        found(helper, calls, "item", "minecraft:iron_ingot", "c:ingots", false);
        found(helper, calls, "item", "minecraft:coal", "c:gems", true, 9);
        found(helper, calls, "item", "minecraft:diamond", "c:gems", false, 9);
        found(helper, calls, "item", "kubejs:x_rod", "c:rods", true, 10);
        found(helper, calls, "item", "minecraft:iron_ingot", "c:all", true, 11);
        found(helper, calls, "item", "minecraft:apple", "c:all", true);
        found(helper, calls, "item", "thaumcraft:alumentum", "c:mods", true, 12);
        found(helper, calls, "item", "minecraft:stick", "c:gone", false, 13);
        found(helper, calls, "item", "minecraft:apple", "c:whatever", false, 14);
        found(helper, calls, "item", "minecraft:clay_ball", "c:late", true, 16);
        found(helper, calls, "block", "minecraft:stone", "c:ingots", true, 18);
        found(helper, calls, "item", "minecraft:stone", "c:ingots", true);
        found(helper, calls, "block", "kubejs:ore", "c:ores", true, 2);
        found(helper, calls, "item", "kubejs:ore", "c:ores", true);
        found(helper, calls, "item", "kubejs:other", "c:ores", true, 3);
        helper.succeed();
    }

    /** Scripts that players have must stay readable: a changed format needs a reader of the old one. */
    @GameTest(template = "empty")
    public static void oldScriptsAreRead(GameTestHelper helper) throws IOException {
        String old = """
                // priority: -100
                // Written by KubeJS IGE, which also reads it. Put scripts of your own into other files.
                ServerEvents.recipes(event => {
                  event.remove({ id: 'minecraft:tnt' })
                  event.remove({ id: 'minecraft:piston' })
                  event.custom({
                    "type": "minecraft:crafting_shapeless",
                    "ingredients": [
                      {
                        "item": "minecraft:paper"
                      }
                    ],
                    "result": {
                      "id": "minecraft:piston",
                      "count": 1
                    }
                  }).id('minecraft:piston')
                })

                RecipeViewerEvents.removeEntries('item', event => {
                  event.remove('minecraft:dirt')
                })

                ServerEvents.tags('item', event => {
                  event.add('c:ingots', 'minecraft:apple')
                })

                // Takes items out of tags, also those that are there through another tag
                ServerEvents.generateData('last', event => {
                  event.json('c:tags/item/gems', { values: [], remove: ['minecraft:coal', 'minecraft:diamond'] })
                })
                """;
        Script.Content content = Script.read(old);
        helper.assertTrue(content.changes().size() == 2 && content.hidden().size() == 1 && content.tags().size() == 3, "version 1.13.0");
        String now = old.replace("ServerEvents.recipes(event => {\n", """
                ServerEvents.recipes(event => {
                  // Also recipes that other scripts added can be removed
                  event.addedRecipes.forEach(r => event.originalRecipes.put(r.serializeChanges().getOrCreateId(), r))
                """);
        helper.assertTrue(Script.text(content).equals(now) && Script.read(now).equals(content), "version 1.13.1");
        try {
            Script.read(old + "// mine");
            helper.fail("a comment of the player would be lost");
        } catch (IOException e) {
            helper.succeed();
        }
    }

    private static void found(GameTestHelper helper, List<Scripts.Call> calls, String kind, String id, String tag, boolean adds, Integer... lines) {
        List<Integer> found = Scripts.find(calls, kind, ResourceLocation.parse(id), ResourceLocation.parse(tag), adds,
                other -> other.toString().equals("c:ingots") && id.endsWith("_ingot")).stream().map(Net.Place::line).toList();
        helper.assertTrue(found.equals(List.of(lines)), kind + " " + id + " in " + tag + " " + adds + ": " + found);
    }

    /** What the fields of a loot table show can be written back without a change of the table. */
    @GameTest(template = "empty")
    public static void dropsKeepWhatTheyAre(GameTestHelper helper) throws IOException {
        helper.assertTrue(dropsThatChange(helper.getLevel().getServer()).isEmpty(), "changed: " + dropsThatChange(helper.getLevel().getServer()));
        JsonObject pool = new JsonObject();
        JsonObject entry = Pool.entry(JsonParser.parseString("{'item':'minecraft:stick'}").getAsJsonObject());
        new Pool(pool).add(entry);
        new Pool(pool).chance(new Pool.Chance(new BigDecimal("0.25"), new BigDecimal("0.05"), BigDecimal.ZERO));
        Pool.looting(entry, BigDecimal.TWO);
        Pool.count(entry, new Pool.Range(BigDecimal.ONE, BigDecimal.TEN));
        new Pool(pool).player(true);
        helper.assertTrue(pool.toString().contains("'unenchanted_chance':0.25,'enchanted_chance':{'type':'minecraft:linear','base':0.30,'per_level_above_first':0.05}".replace('\'', '"')), "chance " + pool);
        helper.assertTrue(Pool.list(entry, "functions").size() == 2 && Pool.list(pool, "conditions").size() == 2 && new Pool(pool).extras(entry).isEmpty(), "fields " + pool);
        new Pool(pool).chance(new Pool.Chance(BigDecimal.ONE, BigDecimal.ZERO, BigDecimal.ZERO));
        new Pool(pool).player(false);
        Pool.looting(entry, BigDecimal.ZERO);
        Pool.count(entry, Pool.Range.ONE);
        helper.assertTrue(pool.equals(JsonParser.parseString("{'entries':[{'type':'minecraft:item','name':'minecraft:stick'}]}")), "the usual leaves nothing behind: " + pool);
        helper.succeed();
    }

    /** @return the tables that are not the same after each field is set to what it shows */
    public static List<String> dropsThatChange(MinecraftServer server) throws IOException {
        List<String> changed = new ArrayList<>();
        for (ResourceLocation id : Drops.all(server)) {
            JsonObject before = Drops.file(server, id);
            JsonObject after = before.deepCopy();
            for (JsonObject json : Pool.list(after, "pools")) {
                Pool pool = new Pool(json);
                if (pool.rolls() != null) {
                    pool.rolls(pool.rolls());
                }
                if (pool.chance() != null) {
                    pool.chance(pool.chance());
                }
                if (!pool.player()) {
                    pool.player(true);
                    pool.player(false);
                }
                for (JsonObject entry : pool.entries().stream().filter(Pool::hasSlot).toList()) {
                    if (Pool.count(entry) != null && !Pool.count(entry).isOne()) { // one is left out, which means the same
                        Pool.count(entry, Pool.count(entry));
                    }
                    if (Pool.looting(entry) != null) {
                        Pool.looting(entry, Pool.looting(entry));
                    }
                    JsonObject other = entry.deepCopy();
                    Pool.item(other, Pool.item(entry));
                    if (!Pool.item(other).equals(Pool.item(entry))) {
                        changed.add(id + " item " + entry);
                    }
                }
            }
            var ops = server.registryAccess().createSerializationContext(JsonOps.INSTANCE);
            var codec = LootTable.DIRECT_CODEC;
            if (!codec.encodeStart(ops, codec.parse(ops, before).getOrThrow()).getOrThrow().equals(codec.encodeStart(ops, codec.parse(ops, after).getOrThrow()).getOrThrow())) {
                changed.add(id + " " + after);
            }
        }
        return changed;
    }

    private EditorTests() {}

    /** A table full of different things keeps each in its place, and a small pattern lies in the middle of a big table. */
    @GameTest(template = "empty")
    public static void gridKeepsPlaces(GameTestHelper helper) {
        JsonElement[] cells = new JsonElement[Grid.MOST * Grid.MOST];
        for (int i = 0; i < cells.length; i++) {
            cells[i] = new JsonPrimitive("item " + i);
        }
        JsonObject recipe = new JsonObject();
        Grid.write(recipe, cells, Grid.MOST);
        helper.assertTrue(Grid.fits(recipe) && recipe.getAsJsonObject("key").size() == cells.length, "every thing has a letter");
        helper.assertTrue(Arrays.equals(Grid.read(recipe, Grid.MOST), cells), "the full table reads as it was written");
        JsonElement[] corner = new JsonElement[cells.length];
        corner[cells.length - 1] = cells[0];
        Grid.write(recipe, corner, Grid.MOST);
        helper.assertTrue(recipe.getAsJsonArray("pattern").size() == 1 && cells[0].equals(Grid.read(recipe, Grid.MOST)[cells.length / 2]), "the empty edges are left out");
        JsonObject loose = new JsonObject();
        corner[3] = cells[1];
        Grid.writeList(loose, corner);
        JsonElement[] again = Grid.read(loose, 3);
        helper.assertTrue(loose.getAsJsonArray("ingredients").size() == 2 && again.length == 9 && again[0].equals(cells[1]) && again[1].equals(cells[0]),
                "a list has no gaps");
        helper.succeed();
    }

    /** What a recipe makes is found however it is written, and what it takes is not. */
    @GameTest(template = "empty")
    public static void findsWhatIsMade(GameTestHelper helper) {
        for (String json : List.of("{'output':{'id':'minecraft:stick','count':2},'inputs':[{'item':'minecraft:dirt'}]}",
                "{'outputs':[{'item':{'id':'minecraft:stick'},'chance':0.5}],'input':'minecraft:dirt'}",
                "{'data':{'result':'minecraft:stick','ingredients':['minecraft:dirt']}}",
                "{'output':{'raw:itemstack':'minecraft:stick'},'top':{'raw:item':'minecraft:dirt'}}")) {
            helper.assertTrue(Shape.makes(JsonParser.parseString(json), Items.STICK), "makes a stick: " + json);
            helper.assertFalse(Shape.makes(JsonParser.parseString(json), Items.DIRT), "takes dirt: " + json);
        }
        helper.succeed();
    }
}
