package kubejsige.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import kubejsige.KubeJsIge;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.Nullable;

/** The blocks that have to stand in the world to make a recipe, with its items on them. The middle is at zero. */
record Build(List<Part> parts, List<Held> items) {
    record Part(BlockPos pos, BlockState state) {}

    /** @param up the axis it spins around */
    record Held(Vec3 pos, float size, ItemDisplayContext as, Direction up, List<ItemStack> stacks) {}

    static final String FUSION = "draconicevolution:fusion_crafting";
    /** The weakest injectors for each tech level of Draconic Evolution, in its order. */
    static final Map<String, String> INJECTORS = new LinkedHashMap<>();

    static {
        INJECTORS.put("draconium", "draconicevolution:basic_crafting_injector");
        INJECTORS.put("wyvern", "draconicevolution:wyvern_crafting_injector");
        INJECTORS.put("draconic", "draconicevolution:awakened_crafting_injector");
        INJECTORS.put("chaotic", "draconicevolution:chaotic_crafting_injector");
    }

    private static final List<String> VOID_MINERS =
            List.of("litherite", "erodium", "kyronite", "pladium", "ionite", "aethium", "nanorite", "xerothium");

    /** @return null when the recipe needs no more than one block, or its mod is not known here */
    static @Nullable Build of(String type, JsonObject recipe) {
        Build build = new Build(new ArrayList<>(), new ArrayList<>());
        try {
            switch (type) {
                case "thaumcraft:infusion", "thaumcraft:infusion_enchantment", "thaumcraft:infusion_upgrade", "thaumcraft:infusion_runic" ->
                        build.infusion(recipe);
                case FUSION -> build.fusion(recipe);
                case "neovitae:ara_vitae_recipe" -> build.bloodAltar(recipe);
                case "roots:pyre", "roots:pyre_pedestal", "roots:grove" -> build.roots(type, GsonHelper.getAsJsonObject(recipe, "data"));
                case "tconstruct:alloy", "tconstruct:melting", "tconstruct:ore_melting", "tconstruct:damageable_melting",
                        "tconstruct:entity_melting" -> build.smeltery(recipe);
                case "envirotech:void_miner_drops", "envirotech:void_miner_program" -> build.voidMiner(recipe);
                default -> {}
            }
        } catch (IOException | ReflectiveOperationException | RuntimeException e) { // a recipe half written, or another version of its mod
            KubeJsIge.LOGGER.debug("No preview of {}", type, e);
            return null;
        }
        return build.parts.size() < 2 ? null : build;
    }

    // ------------------------------------------------------------------ the structures

    /** Pedestals stand in opposite pairs, or the altar loses stability. */
    private void infusion(JsonObject recipe) {
        this.put(0, 0, 0, block("thaumcraft:infusion_matrix"));
        this.pedestal(0, -2, 0, "thaumcraft:pedestal_arcane", recipe.get("central"));
        BlockState pillar = block("thaumcraft:pillar_arcane");
        this.put(-1, -2, -1, with(pillar, "facing", "east"));
        this.put(-1, -2, 1, with(pillar, "facing", "north"));
        this.put(1, -2, -1, with(pillar, "facing", "south"));
        this.put(1, -2, 1, with(pillar, "facing", "west"));
        JsonArray around = list(recipe, "components");
        this.ring(around, -2, Mth.clamp(Mth.ceil(around.size() / 3.0F), 3, 8), "thaumcraft:pedestal_arcane");
    }

    /** Injectors look at the core from at least three blocks, at most one block beside its axis, with nothing between. */
    private void fusion(JsonObject recipe) {
        this.put(0, 0, 0, block("draconicevolution:crafting_core"));
        this.items.add(new Held(Vec3.ZERO, 0.5F, ItemDisplayContext.FIXED, Direction.UP, stacks(recipe.get("catalyst"))));
        BlockState injector = block(INJECTORS.getOrDefault(GsonHelper.getAsString(recipe, "techLevel", ""), INJECTORS.get("draconium")));
        List<Direction> sides = List.of(Direction.EAST, Direction.WEST, Direction.SOUTH, Direction.NORTH);
        JsonArray all = list(recipe, "ingredients");
        int count = Math.min(all.size(), 36); // shortcut: nine on each of four sides, use the top and the bottom when a recipe needs more
        for (int i = 0; i < count; i++) {
            Direction side = sides.get(i % 4);
            int row = i / 12;
            int inRow = Math.min(3, (count - i % 4 + 3) / 4 - row * 3);
            int column = i / 4 % 3;
            int across = inRow == 1 ? 0 : inRow == 2 ? column * 2 - 1 : column - 1;
            BlockPos pos = BlockPos.ZERO.relative(side, 3).relative(side.getClockWise(), across).above(row == 2 ? -1 : row);
            Direction facing = side.getOpposite();
            this.parts.add(new Part(pos, with(injector, "facing", facing.getName())));
            this.items.add(new Held(Vec3.atLowerCornerOf(pos).add(Vec3.atLowerCornerOf(facing.getNormal()).scale(0.45)), 0.5F,
                    ItemDisplayContext.FIXED, facing, stacks(all.get(i))));
        }
    }

    private void bloodAltar(JsonObject recipe) throws IOException {
        int tier = GsonHelper.getAsInt(recipe, "minTier", 0);
        List<Path> files;
        try (Stream<Path> found = Files.list(resource("neovitae", "neovitae/altar_tier"))) {
            files = found.toList();
        }
        for (Path file : files) {
            JsonObject altar = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            if (GsonHelper.getAsInt(altar, "tier") != tier) {
                continue;
            }
            for (JsonElement component : altar.getAsJsonArray("components")) { // also the optional pillars, or their capstones would float
                JsonArray pos = component.getAsJsonObject().getAsJsonArray("pos");
                String valid = component.getAsJsonObject().get("valid").getAsString();
                BlockState state = valid.equals("#neovitae:altar/runes") ? block("neovitae:rune_blank")
                        : valid.startsWith("#") ? first(valid.substring(1)) : block(valid);
                this.put(pos.get(0).getAsInt(), pos.get(1).getAsInt(), pos.get(2).getAsInt(), state);
            }
        }
        this.hold(0, 0.75, 0, recipe.get("input"));
    }

    /** The conditions of a recipe say which stones have to stand near. */
    private void roots(String type, JsonObject data) throws IOException {
        List<BlockState> stones = new ArrayList<>();
        for (JsonElement name : list(data, "conditions")) {
            ResourceLocation id = ResourceLocation.parse(name.getAsString());
            Path file = resource(id.getNamespace(), "roots/conditions/" + id.getPath() + ".json");
            JsonObject condition = Files.exists(file) ? JsonParser.parseString(Files.readString(file)).getAsJsonObject() : new JsonObject();
            if (List.of("roots:pillar_condition", "roots:grove_stone_condition").contains(GsonHelper.getAsString(condition, "type", ""))) {
                stones.add(with(first(condition.get("tag").getAsString()), "active",
                        String.valueOf(GsonHelper.getAsString(condition, "state", "").equals("active"))));
            }
        }
        this.put(0, 0, 0, type.equals("roots:grove") ? with(block("roots:grove_crafter"), "active", "true") : block("roots:pyre"));
        if (!type.equals("roots:pyre")) {
            this.ring(list(data, "ingredients"), 0, 3, type.equals("roots:grove") ? "roots:grove_pedestal" : "roots:ritual_pedestal");
        }
        for (int i = 0; i < stones.size(); i++) {
            double angle = Math.PI * (2.0 * i / stones.size() - 0.25);
            int x = (int) Math.round(5.0 * Math.cos(angle));
            int z = (int) Math.round(5.0 * Math.sin(angle));
            this.put(x, 0, z, with(stones.get(i), "part", "bottom"));
            this.put(x, 1, z, with(stones.get(i), "part", "middle"));
            this.put(x, 2, z, with(stones.get(i), "part", "top"));
        }
    }

    /** A smeltery may be of any size; this is one with nine blocks inside. */
    private void smeltery(JsonObject recipe) {
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                boolean wall = Math.abs(x) == 2 || Math.abs(z) == 2;
                for (int y = 0; y <= (wall ? 2 : 0); y++) {
                    BlockState state = block(z != 2 || y != 1 || Math.abs(x) == 2 ? "tconstruct:seared_bricks"
                            : x == 0 ? "tconstruct:smeltery_controller" : x == 1 ? "tconstruct:seared_fuel_tank" : "tconstruct:seared_drain");
                    this.put(x, y, z, with(with(state, "facing", "south"), "in_structure", "true"));
                }
            }
        }
        this.hold(0, 1, 0, recipe.get("ingredient"));
    }

    /** Envirotech keeps its structures in code only. They are written lying down, and the miner looks into the ground. */
    private void voidMiner(JsonObject recipe) throws ReflectiveOperationException {
        int tier = VOID_MINERS.size() + 1;
        for (JsonElement drop : list(recipe, "config")) {
            JsonArray tiers = list(drop.getAsJsonObject(), "tiers");
            for (JsonElement one : tiers) {
                tier = Math.min(tier, one.getAsInt());
            }
            tier = tiers.isEmpty() ? 1 : tier;
        }
        tier = tier > VOID_MINERS.size() ? 1 : tier;
        Object structure = Class.forName("com.valoryk.envirotech.m_voidminer.MVoidMiner").getField("TIER_" + tier).get(null);
        Map<?, ?> states = (Map<?, ?>) field(structure, "creativeStates");
        for (Map.Entry<?, ?> entry : ((Map<?, ?>) field(structure, "layoutListMap")).entrySet()) {
            // the first tier does not say what stands for its modifiers, the others do
            BlockState state = states.get(entry.getKey()) instanceof BlockState known ? known : block("envirocore:null_modifier");
            for (Object at : (Collection<?>) field(entry.getValue(), "positions")) {
                this.put((int) field(at, "x"), -(int) field(at, "z"), (int) field(at, "y"), state);
            }
        }
        this.put(0, 0, 0, with(block("envirotech:" + VOID_MINERS.get(tier - 1) + "_void_miner_ccu"), "facing", "down"));
    }

    // ------------------------------------------------------------------ what they are made of

    private void put(int x, int y, int z, BlockState state) {
        this.parts.add(new Part(new BlockPos(x, y, z), state));
    }

    private void hold(double x, double y, double z, @Nullable JsonElement item) {
        this.items.add(new Held(new Vec3(x, y, z), 1.25F, ItemDisplayContext.GROUND, Direction.UP, stacks(item)));
    }

    private void pedestal(int x, int y, int z, String block, @Nullable JsonElement item) {
        this.put(x, y, z, block(block));
        this.hold(x, y + 0.4, z, item);
    }

    /** Every second one stands opposite the one before. */
    private void ring(JsonArray items, int y, int radius, String pedestal) {
        for (int i = 0; i < items.size(); i++) {
            double angle = Math.PI * (i / 2) / ((items.size() + 1) / 2);
            int side = i % 2 == 0 ? 1 : -1;
            this.pedestal(side * (int) Math.round(radius * Math.cos(angle)), y, side * (int) Math.round(radius * Math.sin(angle)), pedestal,
                    items.get(i));
        }
    }

    private static JsonArray list(JsonObject object, String key) {
        return GsonHelper.getAsJsonArray(object, key, new JsonArray());
    }

    private static List<ItemStack> stacks(@Nullable JsonElement value) {
        if (value == null) {
            return List.of();
        }
        if (value.isJsonObject() && value.getAsJsonObject().get("ingredient") instanceof JsonObject inner) {
            return stacks(inner);
        }
        List<ItemStack> stacks = Json.stacks(value, false);
        return stacks.isEmpty() ? Shape.items(value) : stacks;
    }

    private static BlockState block(String id) {
        return BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse(id)).orElseThrow().defaultBlockState();
    }

    /** The first block of a tag. An empty one means that any full block will do. */
    private static BlockState first(String tag) {
        return BuiltInRegistries.BLOCK.getTag(TagKey.create(Registries.BLOCK, ResourceLocation.parse(tag)))
                .flatMap(all -> all.stream().findFirst()).map(holder -> holder.value()).orElse(Blocks.STONE_BRICKS).defaultBlockState();
    }

    /** The state with the property set, if the block has it. */
    private static BlockState with(BlockState state, String name, String value) {
        Property<?> property = state.getBlock().getStateDefinition().getProperty(name);
        return property == null ? state : with(state, property, value);
    }

    private static <T extends Comparable<T>> BlockState with(BlockState state, Property<T> property, String value) {
        return property.getValue(value).map(found -> state.setValue(property, found)).orElse(state);
    }

    private static Path resource(String mod, String path) {
        return ModList.get().getModFileById(mod).getFile().findResource("data/" + mod + "/" + path);
    }

    private static Object field(Object of, String name) throws ReflectiveOperationException {
        Field field = of.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(of);
    }
}
