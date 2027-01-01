package kubejsige.client;

import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/** A number, with its name above. */
final class Slider extends AbstractSliderButton {
    private final String name;
    private final IntSupplier now;
    private final IntConsumer set;
    private final int min;
    private final int max;
    private final int color;

    /** @param name the key of a text that takes the number */
    Slider(int x, int y, int width, String name, IntSupplier now, IntConsumer set, int min, int max, int color) {
        super(x, y, width, 26, Component.empty(), 0.0);
        this.name = name;
        this.now = now;
        this.set = set;
        this.min = min;
        this.max = max;
        this.color = color;
        this.read();
    }

    /** The red, the green and the blue part of a color. */
    static List<Slider> rgb(int width, IntSupplier color, IntConsumer set) {
        return List.of(part(width, "kubejsige.red", 16, 0xFFE5484D, color, set), part(width, "kubejsige.green", 8, 0xFF3FB868, color, set),
                part(width, "kubejsige.blue", 0, 0xFF4C86F0, color, set));
    }

    private static Slider part(int width, String name, int shift, int tint, IntSupplier color, IntConsumer set) {
        return new Slider(0, 0, width, name, () -> color.getAsInt() >> shift & 255, part -> set.accept(color.getAsInt() & ~(255 << shift) | part << shift), 0, 255, tint);
    }

    private void read() {
        this.value = (this.now.getAsInt() - this.min) / (double) (this.max - this.min);
        this.updateMessage();
    }

    private int number() {
        return (int) Math.round(Mth.lerp(this.value, this.min, this.max));
    }

    @Override
    protected void updateMessage() {
        this.setMessage(Component.translatable(this.name, this.number()));
    }

    @Override
    protected void applyValue() {
        this.set.accept(this.number());
    }

    @Override
    public void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partial) {
        if (this.number() != this.now.getAsInt()) { // it was typed
            this.read();
        }
        boolean hot = this.isHoveredOrFocused();
        float knob = this.getX() + (float) this.value * (this.width - 8);
        Ui.text(g, this.getMessage(), this.getX(), this.getY(), this.width, hot ? Ui.TEXT : Ui.MUTED);
        Ui.round(g, this.getX(), this.getY() + 16, this.width, 4, 2, Ui.LINE);
        Ui.round(g, this.getX(), this.getY() + 16, knob - this.getX() + 4, 4, 2, this.color);
        Ui.round(g, knob, this.getY() + 14, 8, 8, 4, Ui.TEXT);
    }
}
