package kubejsige.client;

import com.google.gson.JsonElement;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Stream;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.navigation.CommonInputs;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import org.jetbrains.annotations.Nullable;
import kubejsige.client.ChoiceModal.Choice;
import kubejsige.client.Schema.Kind;
import kubejsige.client.Ui.Icon;

/** A slot of a recipe: left click chooses, right click clears, JEI can drop on it. The screen tells a click from a drag. */
final class Slot extends AbstractWidget {
    /** The cell of the grid, -1 elsewhere: only within the grid can an ingredient be drawn over more slots. */
    final int cell;
    @Nullable final JsonElement value;
    private final Kind kind;
    private final List<ItemStack> stacks;
    private final List<String> names;
    private final boolean missing;
    /** How the mod writes what is in the slot; for LOOSE and FLUID, never null there. */
    @Nullable private final JsonElement form;
    private final List<FluidStack> fluids;
    private final boolean clears;
    private final Consumer<JsonElement> set;
    private final Ui.Fade hover = new Ui.Fade();
    private float zoom = 1.0F;
    /** Empties the slots around as well, those with what it is asked for in them; null where the slot stands alone. */
    @Nullable Consumer<Predicate<JsonElement>> sweep;

    /** @param set gets null when the slot is cleared */
    Slot(Kind kind, int cell, Component label, @Nullable JsonElement value, boolean missing, Consumer<JsonElement> set) {
        this(kind, cell, label, value, null, missing, true, set);
    }

    /** A slot in a recipe of another mod. */
    Slot(Shape.Is is, Component label, @Nullable JsonElement value, JsonElement form, boolean missing, boolean clears, Consumer<JsonElement> set) {
        this(is == Shape.Is.FLUID ? Kind.FLUID : Kind.LOOSE, -1, label, value, form, missing, clears, set);
    }

    private Slot(Kind kind, int cell, Component label, @Nullable JsonElement value, @Nullable JsonElement form, boolean missing, boolean clears, Consumer<JsonElement> set) {
        super(0, 0, kind == Kind.RESULT || kind == Kind.ITEM ? 28 : 20, kind == Kind.RESULT || kind == Kind.ITEM ? 28 : 20, label);
        this.kind = kind;
        this.cell = cell;
        this.value = value;
        this.form = form;
        this.clears = clears;
        this.stacks = value == null || kind == Kind.FLUID ? List.of() : kind == Kind.LOOSE ? Shape.items(value) : Json.stacks(value, this.isResult());
        this.fluids = value == null || kind != Kind.FLUID ? List.of() : Shape.fluids(value);
        this.names = value == null ? List.of() : form != null ? List.of(Shape.text(value)) : Json.names(value);
        this.missing = missing;
        this.set = set;
    }

    /** @param side of the slot, {@code zoom} times bigger is only what lies in it */
    void zoom(float zoom, int side) {
        this.zoom = zoom;
        this.setSize(side, side);
    }

    private boolean isResult() {
        return this.kind == Kind.RESULT || this.kind == Kind.ITEM;
    }

    /** Puts an item in; one that takes the place of a result keeps its count. */
    void accept(ItemStack stack, boolean alternative) {
        if (this.kind == Kind.LOOSE) {
            this.set.accept(Shape.item(this.form, stack));
        } else if (this.isResult()) {
            int count = this.kind == Kind.ITEM || this.stacks.isEmpty() ? 1 : this.stacks.getFirst().getCount();
            this.set.accept(Json.result(stack.copyWithCount(count), this.kind == Kind.RESULT));
        } else {
            this.put(Json.ingredient(stack), alternative);
        }
    }

    void put(JsonElement ingredient, boolean alternative) {
        this.set.accept(alternative ? Json.either(this.value, ingredient) : ingredient);
    }

    void choose() {
        this.playDownSound(Minecraft.getInstance().getSoundManager());
        Runnable clear = this.value == null || !this.clears ? null : () -> this.set.accept(null);
        if (this.kind == Kind.FLUID) {
            new ChoiceModal(this.getMessage(), this.fluidChoices(), false).open();
        } else if (this.kind == Kind.LOOSE) {
            new PickScreen(this.getMessage(), this::accept, Shape.takesTag(this.form) ? (tag, more) -> this.set.accept(Shape.tag(this.form, tag.getAsJsonObject().get("tag").getAsString())) : null, clear).open();
        } else {
            new PickScreen(this.getMessage(), this::accept, this.isResult() ? null : this::put, clear).open();
        }
    }

    boolean isFluid() {
        return this.kind == Kind.FLUID;
    }

    void accept(Fluid fluid) {
        this.set.accept(Shape.fluid(this.form, BuiltInRegistries.FLUID.getKey(fluid)));
    }

    private List<Choice> fluidChoices() {
        Stream<Choice> fluids = BuiltInRegistries.FLUID.stream().filter(f -> f != Fluids.EMPTY && f.defaultFluidState().isSource()).map(f -> {
            FluidStack stack = new FluidStack(f, 1000);
            return new Choice(stack.getHoverName(), Component.literal(BuiltInRegistries.FLUID.getKey(f).toString()), (g, x, y) -> Ui.fluid(g, stack, x, y), () -> this.fluids.size() == 1 && this.fluids.getFirst().is(f), () -> this.accept(f));
        });
        Stream<Choice> tags = !Shape.takesTag(this.form) ? Stream.empty() : BuiltInRegistries.FLUID.getTags().filter(t -> t.getSecond().size() > 0).map(t -> {
            FluidStack stack = new FluidStack(t.getSecond().get(0).value(), 1000);
            String id = t.getFirst().location().toString();
            return new Choice(Component.literal("#" + id), null, (g, x, y) -> Ui.fluid(g, stack, x, y), () -> false, () -> this.set.accept(Shape.tag(this.form, id)));
        });
        return Stream.concat(fluids, tags).sorted(Comparator.comparing((Choice c) -> c.name().getString().startsWith("#")).thenComparing(c -> c.name().getString())).toList();
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        boolean more = this.sweep != null && Screen.hasShiftDown();
        boolean all = more && !Screen.hasControlDown();
        if (button != 1 || !all && (this.value == null || !this.clears) || !this.clicked(mouseX, mouseY)) {
            return false;
        }
        this.playDownSound(Minecraft.getInstance().getSoundManager());
        if (more) {
            this.sweep.accept(all ? any -> true : this.value::equals);
        } else {
            this.set.accept(null);
        }
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (CommonInputs.selected(key)) {
            this.choose();
            return true;
        }
        return false;
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partial) {
        float hot = this.hover.to(this.isHoveredOrFocused());
        int line = this.missing && this.value == null ? Ui.RED : this.isResult() && this.value != null ? Ui.mix(0xFF6B5A2E, Ui.GOLD, hot) : Ui.mix(Ui.tone(0xFF473D62), Ui.ACCENT, hot);
        Ui.box(g, this.getX(), this.getY(), this.width, this.height, 5, Ui.mix(Ui.FIELD, Ui.tone(0xFF2C2440), hot), line);
        float inset = (this.width - 16 * this.zoom) / 2;
        g.pose().pushPose();
        g.pose().translate(this.getX() + inset, this.getY() + inset, 0.0F);
        g.pose().scale(this.zoom, this.zoom, 1.0F);
        if (!this.fluids.isEmpty()) {
            Ui.fluid(g, this.fluids.get((int) (Util.getMillis() / 1000L % this.fluids.size())), 0, 0);
        } else if (!this.stacks.isEmpty()) {
            ItemStack stack = this.stacks.get((int) (Util.getMillis() / 1000L % this.stacks.size()));
            g.renderItem(stack, 0, 0);
            g.renderItemDecorations(Ui.font(), this.isResult() ? stack.copyWithCount(1) : stack, 0, 0); // the count stands below
            if (this.names.size() > 1 || !this.names.isEmpty() && this.names.getFirst().startsWith("#")) {
                g.pose().pushPose();
                g.pose().translate(0.0F, 0.0F, 200.0F);
                g.drawString(Ui.font(), this.names.size() > 1 ? "+" : "#", -1, -1, Ui.GOLD, true);
                g.pose().popPose();
            }
        } else if (this.value != null) { // an empty tag, or an item that is not in this game
            Ui.centered(g, Component.literal("?"), 8, 4, 16, Ui.RED);
        } else {
            Ui.icon(g, Icon.PLUS, 4, 4, 8, Ui.mix(Ui.tone(0xFF4A4163), Ui.TEXT, hot));
        }
        g.pose().popPose();
        if (this.isHovered()) {
            this.tell();
        }
    }

    private void tell() {
        List<Component> lines = new ArrayList<>();
        if (this.stacks.size() == 1) {
            lines.add(this.stacks.getFirst().getHoverName());
        } else if (this.fluids.size() == 1) {
            lines.add(this.fluids.getFirst().getHoverName());
        } else {
            lines.add(this.getMessage());
        }
        this.names.stream().limit(10).forEach(name -> lines.add(Component.literal(name.length() > 90 ? name.substring(0, 90) + "…" : name).withStyle(ChatFormatting.GRAY)));
        lines.add(Component.translatable(this.value == null ? "kubejsige.slot_empty" : this.clears ? "kubejsige.slot" : "kubejsige.slot_fixed").withStyle(ChatFormatting.DARK_GRAY));
        if (this.cell >= 0 && this.value != null) {
            lines.add(Component.translatable("kubejsige.slot_drag").withStyle(ChatFormatting.DARK_GRAY));
        }
        if (this.sweep != null && this.value != null) {
            lines.add(Component.translatable("kubejsige.slot_all").withStyle(ChatFormatting.DARK_GRAY));
            lines.add(Component.translatable("kubejsige.slot_same").withStyle(ChatFormatting.DARK_GRAY));
        }
        Ui.tooltip(lines);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, this.stacks.isEmpty() ? this.getMessage() : this.stacks.getFirst().getHoverName());
    }
}
