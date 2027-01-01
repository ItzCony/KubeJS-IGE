package kubejsige.client;

import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import kubejsige.client.Ui.Icon;

/** A field for text. One with the icon of searching can be emptied by a cross. */
class Input extends EditBox {
    @Nullable private final Icon icon;
    private final Ui.Fade light = new Ui.Fade();
    /** Room beside the text. */
    protected int before = 6;
    protected int after = 6;
    /** What is typed cannot be used. */
    boolean wrong;

    Input(@Nullable Icon icon, int width, Component name) {
        super(Ui.font(), 0, 0, width, 18, name);
        this.icon = icon;
        this.setBordered(false);
        this.setTextShadow(false);
        this.setMaxLength(10000);
        if (icon != null) {
            this.before = 19;
            this.after = 18;
        }
    }

    /** A field for a color. */
    static Input hex(IntSupplier color, IntConsumer set) {
        Input hex = new Input(null, 58, Component.translatable("kubejsige.hex"));
        hex.setTooltip(Tooltip.create(hex.getMessage()));
        hex.setMaxLength(7);
        hex.setFilter(text -> text.matches("#?[0-9a-fA-F]{0,6}"));
        hex.setValue(hex(color.getAsInt()));
        hex.setResponder(text -> {
            String digits = text.replace("#", "");
            if (digits.length() == 6 && Integer.parseInt(digits, 16) != (color.getAsInt() & 0xFFFFFF)) {
                set.accept(Integer.parseInt(digits, 16));
            }
        });
        return hex;
    }

    static String hex(int color) {
        return String.format("#%06X", color & 0xFFFFFF);
    }

    Input at(int x, int y) {
        this.setPosition(x, y);
        return this;
    }

    @Override
    public int getInnerWidth() {
        return this.width - this.before - this.after;
    }

    private boolean onCross(double mouseX) {
        return this.icon != null && !this.getValue().isEmpty() && mouseX >= this.getX() + this.width - this.after;
    }

    /** The right button empties a field for searching. */
    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 1 && this.icon != null && this.visible && this.isMouseOver(mouseX, mouseY)) {
            this.click();
            this.setValue("");
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public void onClick(double mouseX, double mouseY) {
        if (this.onCross(mouseX)) {
            this.setValue("");
        } else {
            super.onClick(mouseX - this.before, mouseY);
        }
    }

    protected void decorate(GuiGraphics g, int mouseX, int mouseY) {
        if (this.icon != null) {
            Ui.icon(g, this.icon, this.getX() + 5, this.getY() + 4, 10, Ui.MUTED);
            if (!this.getValue().isEmpty()) {
                Ui.icon(g, Icon.CLOSE, this.getX() + this.width - 14, this.getY() + 5, 8, this.isHovered() && this.onCross(mouseX) ? Ui.TEXT : Ui.MUTED);
            }
        }
    }

    @Override
    public void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partial) {
        this.setTextColor(this.wrong ? Ui.RED : Ui.TEXT); // the player may be choosing another background
        int line = Ui.mix(this.isHovered() ? Ui.tone(0xFF55497A) : Ui.LINE, Ui.ACCENT, this.light.to(this.isFocused()));
        Ui.box(g, this.getX(), this.getY(), this.width, this.height, 5, Ui.FIELD, line);
        this.decorate(g, mouseX, mouseY);
        int x = this.getX();
        int y = this.getY();
        this.setPosition(x + this.before, y + 5); // where vanilla draws the text of a field without a border
        super.renderWidget(g, mouseX, mouseY, partial);
        this.setPosition(x, y);
    }

    protected void click() {
        this.playDownSound(Minecraft.getInstance().getSoundManager());
    }
}
