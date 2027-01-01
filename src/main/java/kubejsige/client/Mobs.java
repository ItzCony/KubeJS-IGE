package kubejsige.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Stream;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;
import org.jetbrains.annotations.Nullable;
import kubejsige.Models;
import kubejsige.Net;
import kubejsige.client.ChoiceModal.Choice;
import kubejsige.client.Ui.Icon;

/** What a data model of Hostile Neural Networks can be of: mobs, or blocks. */
final class Mobs {
    /**
     * Asks for one that has no data model yet.
     *
     * @param id     the model that is edited, null for a new one
     * @param recipe what it has now, null when there is nothing yet
     */
    static void choose(boolean blocks, @Nullable ResourceLocation id, @Nullable JsonObject recipe, Consumer<String> then) {
        Set<String> taken = new HashSet<>(recipe == null ? Set.of() : Models.of(recipe));
        EditorClient.models.forEach((model, json) -> {
            Net.Row row = EditorClient.changes.get(model);
            if (!model.equals(id) && (row == null || row.state() != Net.State.DISABLED)) {
                taken.addAll(Models.of(json));
            }
        });
        Stream<Choice> all = blocks
                ? BuiltInRegistries.BLOCK.stream().filter(block -> block.asItem() != Items.AIR)
                        .map(block -> choice(block.getName(), BuiltInRegistries.BLOCK.getKey(block), new ItemStack(block), then))
                : BuiltInRegistries.ENTITY_TYPE.stream().filter(mob -> mob.canSummon() && DefaultAttributes.hasSupplier(mob))
                        .map(mob -> choice(mob.getDescription(), EntityType.getKey(mob), egg(mob), then));
        new ChoiceModal(Component.translatable(blocks ? "kubejsige.choose_block" : "kubejsige.choose_mob"),
                all.filter(choice -> !taken.contains(choice.detail().getString())).sorted(Comparator.comparing(choice -> choice.name().getString())).toList(), false).open();
    }

    private static Choice choice(Component name, ResourceLocation id, ItemStack icon, Consumer<String> then) {
        return new Choice(name, Component.literal(id.toString()), (g, x, y) -> {
            if (icon.isEmpty()) {
                Ui.icon(g, Icon.ARROW, x + 3, y + 3, 10, Ui.MUTED);
            } else {
                g.renderItem(icon, x, y);
            }
        }, () -> false, () -> then.accept(id.toString()));
    }

    private static ItemStack egg(EntityType<?> mob) {
        SpawnEggItem egg = SpawnEggItem.byId(mob);
        return egg == null ? ItemStack.EMPTY : new ItemStack(egg);
    }

    static Component name(String mob) {
        return Optional.ofNullable(ResourceLocation.tryParse(mob)).flatMap(BuiltInRegistries.ENTITY_TYPE::getOptional).map(EntityType::getDescription).orElse(Component.literal(mob));
    }

    /** A model that gives no loot yet, with the rest as the models of the mod mostly have it. */
    static JsonObject fresh(String type, String of) {
        ResourceLocation id = ResourceLocation.parse(of);
        boolean block = !type.equals(Models.MOBS);
        int color = block ? BuiltInRegistries.BLOCK.get(id).defaultMapColor().col
                : egg(BuiltInRegistries.ENTITY_TYPE.get(id)).getItem() instanceof SpawnEggItem egg ? egg.getColor(0) & 0xFFFFFF : 0;
        String trivia = "hostilenetworks.trivia." + id.getPath();
        JsonObject fresh = JsonParser.parseString("""
                {
                  "type": "%s",
                  "%s": "%s",
                  "variants": [],
                  "name_color": "%s",
                  "display": {%s},
                  "sim_cost": 256,
                  "input": {"item": "hostilenetworks:prediction_matrix"},
                  "base_drop": {"id": "%s"},
                  "trivia": "%s",
                  "fabricator_drops": []%s
                }""".formatted(type, block ? "block" : "entity", id, Input.hex(color == 0 ? 0xFFFFFF : color), block ? "\"scale\": 3" : "",
                block ? "minecraft:cobblestone" : "hostilenetworks:overworld_prediction", I18n.exists(trivia) ? trivia : "",
                block ? ", \"upgrade_conditions\": [{\"condition\": \"minecraft:reference\", \"name\": \"hostilenetworks:not_silk_touch\"}]" : "")).getAsJsonObject();
        if (!block) {
            Figure.fit(fresh);
            if (Figure.number(fresh, "scale") >= 1.0F) { // it is not too big
                fresh.add("display", new JsonObject());
            }
        }
        return fresh;
    }

    private Mobs() {}
}
