package kubejsige.client;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.Nullable;
import kubejsige.Net.Action;
import kubejsige.Net;
import kubejsige.client.Ui.Icon;
import kubejsige.client.UiButton.Style;

/** The tags of an item or of its block: those it has in the game and those the script adds or takes away. */
final class TagScreen extends Modal {
    /** @param change what the script does with it, null when it leaves it alone */
    private record Tag(ResourceLocation id, @Nullable Net.Tag change) {
        @Nullable
        Boolean added() {
            return this.change == null ? null : this.change.added();
        }

        boolean clash() {
            return this.change != null && this.change.clash();
        }
    }

    @Nullable private final Item item;
    @Nullable private final Block block;
    private boolean ofBlock;

    private TagScreen(Component name, @Nullable Item item, @Nullable Block block, boolean ofBlock) {
        super(Component.translatable("kubejsige.tags_of", name));
        this.item = item;
        this.block = block;
        this.ofBlock = ofBlock;
    }

    static TagScreen of(Item item) {
        return new TagScreen(new ItemStack(item).getHoverName(), item, item instanceof BlockItem of ? of.getBlock() : null, false);
    }

    static TagScreen of(Block block) {
        return new TagScreen(block.getName(), block.asItem() == Items.AIR ? null : block.asItem(), block, true);
    }

    @Override
    protected void init() {
        this.middle(360, 280);
        int y = this.top + HEAD + 24;
        this.addRenderableWidget(new Tags(this.left + 10, y, this.panelWidth - 16, this.top + this.panelHeight - 34 - y));
        if (this.item != null && this.block != null) {
            Segments kinds = new Segments(List.of(Component.translatable("kubejsige.item"), Component.translatable("kubejsige.block")), this.ofBlock ? 1 : 0, chosen -> {
                this.ofBlock = chosen == 1;
                this.rebuildWidgets();
            });
            this.addRenderableWidget(kinds.at(this.left + this.panelWidth - 10 - kinds.getWidth(), this.top + HEAD));
        }
        UiButton add = new UiButton(Style.MAIN, Icon.PLUS, Component.translatable("kubejsige.add_tag"), true, () -> this.pick("kubejsige.add_tag", tag -> {}));
        this.addRenderableWidget(add.at(this.left + this.panelWidth - 10 - add.getWidth(), this.top + this.panelHeight - 26));
    }

    @Override
    protected void drawOver(GuiGraphics g, int mouseX, int mouseY, float partial) {
        Component id = Component.literal(this.id().toString());
        Ui.text(g, this.item == null ? Component.translatable("kubejsige.block").append(" ").append(id) : id, this.left + 10, this.top + HEAD + 5, this.panelWidth - 140, Ui.MUTED);
        Ui.text(g, Component.translatable("kubejsige.tags_apply"), this.left + 10, this.top + this.panelHeight - 21, this.panelWidth - 130, Ui.MUTED);
    }

    private ResourceLocation id() {
        return this.ofBlock ? BuiltInRegistries.BLOCK.getKey(this.block) : BuiltInRegistries.ITEM.getKey(this.item);
    }

    private List<Tag> tags() {
        Map<ResourceLocation, Tag> tags = new TreeMap<>();
        (this.ofBlock ? this.block.builtInRegistryHolder() : this.item.builtInRegistryHolder()).tags().forEach(tag -> tags.put(tag.location(), new Tag(tag.location(), null)));
        EditorClient.tags(this.ofBlock).getOrDefault(this.id(), Map.of()).forEach((tag, change) -> tags.put(tag, new Tag(tag, change)));
        return List.copyOf(tags.values());
    }

    private void send(boolean add, ResourceLocation tag) {
        EditorClient.send(this.ofBlock ? add ? Action.ADD_BLOCK_TAG : Action.REMOVE_BLOCK_TAG : add ? Action.ADD_TAG : Action.REMOVE_TAG, this.id(), tag.toString());
    }

    /** @param before what is to be done first with the tag that was chosen, when it is not there yet */
    private void pick(String title, Consumer<ResourceLocation> before) {
        new PickScreen(Component.translatable(title), this.ofBlock, tag -> {
            if (this.tags().stream().noneMatch(t -> t.id().equals(tag) && !Boolean.FALSE.equals(t.added()))) {
                before.accept(tag);
                this.send(true, tag);
            }
        }).open();
    }

    /** Why the change does nothing, and where. */
    private static List<Component> why(Net.Tag change) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable(change.places().isEmpty() ? "kubejsige.clash_unknown" : change.added() ? "kubejsige.clash_added" : "kubejsige.clash_removed").withColor(Ui.GOLD));
        change.places().stream().limit(4).forEach(p -> {
            lines.add(Component.literal(p.file() + ":" + p.line()));
            lines.add(Component.literal("  " + (p.text().length() > 60 ? p.text().substring(0, 60) + "…" : p.text())).withStyle(ChatFormatting.GRAY));
        });
        if (!change.places().isEmpty()) {
            lines.add(Component.translatable("kubejsige.clash_open").withStyle(ChatFormatting.DARK_GRAY));
        }
        return lines;
    }

    private final class Tags extends Pane {
        private static final int ROW = 22;

        private Tags(int x, int y, int w, int h) {
            super(x, y, w, h, TagScreen.this.title);
        }

        /** 0 for the button that takes the tag away or back, 1 for the one that changes it, 2 for the warning, else -1. */
        private int button(double x, double y) {
            double fromRight = this.scroll.room() - 8 - x;
            double down = y % ROW;
            return down < 1 || down >= 17 || fromRight < 0 || fromRight >= 54 ? -1 : (int) (fromRight / 18);
        }

        @Override
        protected void draw(GuiGraphics g, int top, int mouseX, int mouseY) {
            List<Tag> tags = TagScreen.this.tags();
            this.scroll.content(tags.size() * ROW);
            int width = this.scroll.room() - 4;
            for (int i = 0; i < tags.size(); i++) {
                Tag tag = tags.get(i);
                int x = this.getX();
                int y = top + i * ROW;
                boolean over = mouseX >= x && mouseY >= y && mouseY < y + ROW;
                int hot = over ? this.button(mouseX - x, mouseY - top) : -1;
                boolean off = Boolean.FALSE.equals(tag.added());
                int color = tag.added() == null ? 0 : tag.clash() ? Ui.GOLD : off ? Ui.RED : Ui.GREEN;
                Ui.box(g, x, y, width, ROW - 3, 5, over ? Ui.RAISED : Ui.CARD, color == 0 ? Ui.LINE : Ui.mix(Ui.LINE, color, 0.5F));
                this.action(g, tag.added() == null ? Icon.TRASH : Icon.UNDO, tag.added() == null ? "kubejsige.remove_tag" : "kubejsige.undo_tag", x + width - 21, y + 1, hot == 0);
                if (!off) {
                    this.action(g, Icon.EDIT, "kubejsige.change_tag", x + width - 39, y + 1, hot == 1);
                }
                int right = x + width - 42;
                if (tag.clash()) {
                    Ui.icon(g, Icon.WARN, x + width - 54, y + 4, 10, Ui.GOLD);
                    right -= 16;
                    if (hot == 2) {
                        Ui.tooltip(why(tag.change()));
                    }
                }
                if (color != 0) {
                    right -= 3 + Ui.pill(g, Component.translatable(tag.clash() ? "kubejsige.tag_clash" : off ? "kubejsige.tag_removed" : "kubejsige.tag_added"), right, y + 4, color);
                }
                MutableComponent name = Component.literal("#" + tag.id());
                Ui.text(g, off ? name.withStyle(ChatFormatting.STRIKETHROUGH) : name, x + 8, y + 6, right - x - 10, off ? Ui.MUTED : Ui.TEXT);
            }
            if (tags.isEmpty()) {
                Ui.centered(g, Component.translatable("kubejsige.no_tags"), this.getX() + this.width / 2, this.getY() + this.height / 2 - 4, this.width - 10, Ui.MUTED);
            }
        }

        private void action(GuiGraphics g, Icon icon, String name, int x, int y, boolean on) {
            if (on) {
                Ui.round(g, x, y, 16, 16, 4, Ui.tone(0xFF4B3F6B));
                Ui.tooltip(Component.translatable(name));
            }
            Ui.icon(g, icon, x + 3, y + 3, 10, on ? Ui.TEXT : Ui.MUTED);
        }

        @Override
        protected boolean press(double x, double y, int button) {
            List<Tag> tags = TagScreen.this.tags();
            int row = (int) (y / ROW);
            int deed = this.button(x, y);
            if (button != InputConstants.MOUSE_BUTTON_LEFT || deed < 0 || row >= tags.size()) {
                return false;
            }
            Tag tag = tags.get(row);
            if (deed == 0) {
                TagScreen.this.send(Boolean.FALSE.equals(tag.added()), tag.id());
            } else if (deed == 2) {
                if (tag.clash()) {
                    ScriptScreen.open(tag.change().places());
                }
            } else if (!Boolean.FALSE.equals(tag.added())) {
                TagScreen.this.pick("kubejsige.change_tag", chosen -> TagScreen.this.send(false, tag.id()));
            }
            return true;
        }
    }
}
