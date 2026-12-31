package kubejsige.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import kubejsige.client.Ui.Icon;

/** A button as wide as its icon and its word. */
class UiButton extends AbstractButton {
    /** MAIN is the one thing to do on a screen, QUIET has no ground until the mouse is over it. */
    enum Style { MAIN, PLAIN, QUIET, DANGER }

    private final Style style;
    @Nullable private final Icon icon;
    private final Runnable action;
    private final Ui.Fade hover = new Ui.Fade();
    /** Whether the word is shown, or only told by the tooltip. */
    private final boolean labeled;

    UiButton(Style style, @Nullable Icon icon, Component label, boolean labeled, Runnable action) {
        super(0, 0, labeled ? Ui.font().width(label) + (icon == null ? 16 : 27) : 18, 18, label);
        this.style = style;
        this.icon = icon;
        this.labeled = labeled;
        this.action = action;
        if (!labeled) {
            this.setTooltip(Tooltip.create(label));
        }
    }

    UiButton at(int x, int y) {
        this.setPosition(x, y);
        return this;
    }

    @Override
    public void onPress() {
        this.action.run();
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partial) {
        float hot = this.hover.to(this.active && this.isHoveredOrFocused());
        int x = this.getX();
        int y = this.getY();
        int color = this.active ? Ui.TEXT : Ui.tone(0xFF6A637D);
        if (!this.active) {
            Ui.round(g, x, y, this.width, this.height, 5, Ui.CARD);
        } else if (this.style == Style.MAIN) {
            Ui.round(g, x, y, this.width, this.height, 5, Ui.mix(Ui.ACCENT, 0xFFAE88FF, hot), Ui.mix(Ui.ACCENT_DARK, Ui.ACCENT, hot));
            color = 0xFFFFFFFF;
        } else if (this.style == Style.DANGER) {
            Ui.round(g, x, y, this.width, this.height, 5, Ui.mix(0xFFC9424C, 0xFFE25A63, hot));
            color = 0xFFFFFFFF;
        } else if (this.style == Style.PLAIN) {
            Ui.box(g, x, y, this.width, this.height, 5, Ui.mix(Ui.RAISED, Ui.tone(0xFF3D3454), hot), Ui.mix(Ui.LINE, Ui.ACCENT, hot));
        } else {
            Ui.round(g, x, y, this.width, this.height, 5, Ui.alpha(Ui.tone(0xFF3D3454), hot));
            color = Ui.mix(Ui.MUTED, Ui.TEXT, hot);
        }
        int left = this.labeled ? x + 8 : x + 4;
        if (this.icon != null) {
            Ui.icon(g, this.icon, this.labeled ? x + 6 : left, y + 4, 10, color);
            left += 11;
        }
        if (this.labeled) {
            Ui.text(g, this.getMessage(), left, y + 5, x + this.width - left - 4, color);
        }
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        this.defaultButtonNarrationText(output);
    }
}
