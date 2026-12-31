package kubejsige.client;

import kubejsige.client.Ui.Icon;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.common.ModConfigSpec;

/** A setting that is on or off. */
final class Checkbox extends Toggle {
    /** @param name the key of its text; the one of its explanation ends with _help */
    Checkbox(int width, String name, ModConfigSpec.BooleanValue setting) {
        super(width, Component.translatable(name), setting.get(), setting::set);
        this.setTooltip(Tooltip.create(Component.translatable(name + "_help")));
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partial) {
        float at = this.slide.to(this.on);
        int y = this.getY() + 3;
        boolean hot = this.isHoveredOrFocused();
        Ui.box(g, this.getX(), y, 12, 12, 3, Ui.mix(Ui.FIELD, Ui.ACCENT_DARK, at), hot ? Ui.ACCENT : Ui.mix(Ui.LINE, Ui.ACCENT_DARK, at));
        if (this.on) {
            Ui.icon(g, Icon.CHECK, this.getX() + 1, y + 1, 10, 0xFFFFFFFF);
        }
        Ui.text(g, this.getMessage(), this.getX() + 18, this.getY() + 5, this.width - 18, hot ? Ui.TEXT : Ui.MUTED);
    }
}
