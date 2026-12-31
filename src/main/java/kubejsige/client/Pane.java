package kubejsige.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

/** A list that draws its rows itself. */
abstract class Pane extends AbstractWidget {
    protected final Scroll scroll = new Scroll();

    Pane(int x, int y, int w, int h, Component name) {
        super(x, y, w, h, name);
        this.scroll.area(x, y, w, h);
    }

    /** @param top where the first row begins; the mouse is far away when it is not over the list */
    protected abstract void draw(GuiGraphics g, int top, int mouseX, int mouseY);

    /** @param y from the first row, @return whether there was anything */
    protected abstract boolean press(double x, double y, int button);

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partial) {
        boolean over = this.isHovered() && mouseX < this.getX() + this.scroll.room();
        this.scroll.begin(g);
        this.draw(g, this.getY() - this.scroll.offset(), over ? mouseX : -1000, over ? mouseY : -1000);
        this.scroll.end(g, mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!this.clicked(mouseX, mouseY)) {
            return false;
        }
        if (this.scroll.grab(mouseX, mouseY)) {
            return true;
        }
        if (mouseX < this.getX() + this.scroll.room() && this.press(mouseX - this.getX(), mouseY - this.getY() + this.scroll.offset(), button)) {
            this.playDownSound(Minecraft.getInstance().getSoundManager());
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double byX, double byY) {
        return this.scroll.drag(mouseY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return this.scroll.release();
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double sideways, double turned) {
        return this.scroll.scrolled(mouseX, mouseY, turned);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, this.getMessage());
    }
}
