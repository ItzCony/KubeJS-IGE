package kubejsige.client;

import it.unimi.dsi.fastutil.booleans.BooleanConsumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

/** A switch with a word behind it. */
class Toggle extends AbstractButton {
    private final BooleanConsumer set;
    protected final Ui.Fade slide = new Ui.Fade();
    protected boolean on;

    Toggle(int width, Component label, boolean on, BooleanConsumer set) {
        super(0, 0, width, 18, label);
        this.on = on;
        this.set = set;
    }

    @Override
    public void onPress() {
        this.on = !this.on;
        this.set.accept(this.on);
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partial) {
        float at = this.slide.to(this.on);
        int y = this.getY() + 4;
        Ui.box(g, this.getX(), y, 20, 10, 5, Ui.mix(Ui.FIELD, Ui.ACCENT_DARK, at), this.isHoveredOrFocused() ? Ui.ACCENT : Ui.mix(Ui.LINE, Ui.ACCENT_DARK, at));
        Ui.round(g, this.getX() + 2 + 10 * at, y + 2, 6, 6, 3, Ui.mix(Ui.MUTED, 0xFFFFFFFF, at));
        Ui.text(g, this.getMessage(), this.getX() + 25, this.getY() + 5, this.width - 25, this.isHoveredOrFocused() ? Ui.TEXT : Ui.MUTED);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        this.defaultButtonNarrationText(output);
    }
}
