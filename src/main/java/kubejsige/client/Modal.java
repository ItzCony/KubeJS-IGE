package kubejsige.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import kubejsige.client.Ui.Icon;
import kubejsige.client.UiButton.Style;

/** A window over another screen. A click beside it closes it. */
abstract class Modal extends EditorScreen {
    static final int HEAD = 28;

    Modal(Component title) {
        super(title);
    }

    void open() {
        Minecraft.getInstance().pushGuiLayer(this);
    }

    protected void middle(int width, int height) {
        int w = Math.min(width, this.width - 16);
        int h = Math.min(height, this.height - 16);
        this.panel((this.width - w) / 2, (this.height - h) / 2, w, h);
        this.addRenderableWidget(new UiButton(Style.QUIET, Icon.CLOSE, Component.translatable("gui.cancel"), false, this::onClose)
                .at(this.left + w - 24, this.top + 6));
    }

    @Override
    protected void drawFrame(GuiGraphics g, int x, int y, int w, int h) {
        Ui.panel(g, x, y, w, h);
    }

    @Override
    protected void drawPanel(GuiGraphics g, int mouseX, int mouseY) {
        Ui.text(g, this.title, this.left + 10, this.top + 11, this.panelWidth - 40, Ui.TEXT);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!Ui.inside(mouseX, mouseY, this.left, this.top, this.panelWidth, this.panelHeight)) {
            this.onClose();
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public void onClose() {
        super.onClose(); // shows the screen below again
        if (this.minecraft.screen instanceof ListScreen list) {
            list.refresh(); // it may have changed meanwhile
        }
    }
}
