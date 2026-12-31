package kubejsige.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.common.ModConfigSpec;

/** A number of the settings, with its name above. */
final class Slider extends AbstractSliderButton {
    private final String name;
    private final ModConfigSpec.IntValue setting;
    private final int min;
    private final int max;
    private final int color;
    private final Runnable changed;

    /** @param name the key of a text that takes the number */
    Slider(int x, int y, int width, String name, ModConfigSpec.IntValue setting, int min, int max, int color, Runnable changed) {
        super(x, y, width, 26, Component.empty(), 0.0);
        this.name = name;
        this.setting = setting;
        this.min = min;
        this.max = max;
        this.color = color;
        this.changed = changed;
        this.read();
    }

    private void read() {
        this.value = (this.setting.get() - this.min) / (double) (this.max - this.min);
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
        this.setting.set(this.number());
        this.changed.run();
    }

    @Override
    public void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partial) {
        if (this.number() != this.setting.get()) { // it was typed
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
