package kubejsige.client;

import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import kubejsige.client.Ui.Icon;
import kubejsige.client.UiButton.Style;

/** Asks before something is lost. */
final class ConfirmModal extends Modal {
    private final Component text;
    private final Component yes;
    private final Runnable action;
    private List<FormattedCharSequence> lines = List.of();

    ConfirmModal(Component title, Component text, Component yes, Runnable action) {
        super(title);
        this.text = text;
        this.yes = yes;
        this.action = action;
    }

    @Override
    protected void init() {
        this.lines = this.font.split(this.text, Math.min(230, this.width - 40));
        this.middle(250, HEAD + this.lines.size() * 10 + 38);
        UiButton sure = new UiButton(Style.DANGER, null, this.yes, true, () -> {
            this.onClose();
            this.action.run();
        });
        UiButton no = new UiButton(Style.PLAIN, null, Component.translatable("kubejsige.stay"), true, this::onClose);
        int y = this.top + this.panelHeight - 26;
        this.addRenderableWidget(no.at(this.left + this.panelWidth - 16 - sure.getWidth() - no.getWidth(), y));
        this.addRenderableWidget(sure.at(this.left + this.panelWidth - 10 - sure.getWidth(), y));
    }

    @Override
    protected void drawPanel(GuiGraphics g, int mouseX, int mouseY) {
        Ui.icon(g, Icon.WARN, this.left + 10, this.top + 9, 11, Ui.GOLD);
        Ui.text(g, this.title, this.left + 26, this.top + 11, this.panelWidth - 56, Ui.TEXT);
        for (int i = 0; i < this.lines.size(); i++) {
            g.drawString(this.font, this.lines.get(i), this.left + 10, this.top + HEAD + 2 + i * 10, Ui.MUTED, false);
        }
    }
}
