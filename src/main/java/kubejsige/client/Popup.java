package kubejsige.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;

/** Where the open list of a field lies, and how it is drawn over everything else. */
record Popup(int left, int top, int width, int row, int count) {
    interface Line {
        void draw(int index, int y);
    }

    /** Under the field, or above it, or where it fits. */
    static Popup of(AbstractWidget field, int left, int width, int row, int count) {
        int height = count * row + 6;
        int below = field.getY() + field.getHeight() + 2;
        int above = field.getY() - 2 - height;
        int lowest = Minecraft.getInstance().getWindow().getGuiScaledHeight() - 4 - height;
        return new Popup(left, below <= lowest ? below : above >= 4 ? above : Math.max(4, lowest), width, row, count);
    }

    /** @return the line under the mouse, or -1 */
    int at(double mouseX, double mouseY) {
        int index = (int) Math.floor((mouseY - this.top - 3) / this.row);
        return mouseX >= this.left && mouseX < this.left + this.width && index >= 0 && index < this.count ? index : -1;
    }

    void draw(GuiGraphics g, int chosen, Line line) {
        g.pose().pushPose();
        g.pose().translate(0.0F, 0.0F, 300.0F);
        Ui.box(g, this.left, this.top, this.width, this.count * this.row + 6, 5, Ui.RAISED, Ui.ACCENT);
        for (int i = 0; i < this.count; i++) {
            int y = this.top + 3 + i * this.row;
            if (i == chosen) {
                Ui.round(g, this.left + 3, y, this.width - 6, this.row, 4, Ui.tone(0xFF4B3F6B));
            }
            line.draw(i, y);
        }
        g.pose().popPose();
    }
}
