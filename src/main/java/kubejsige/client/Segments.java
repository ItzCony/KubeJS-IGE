package kubejsige.client;

import java.util.List;
import java.util.function.IntConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.navigation.CommonInputs;
import net.minecraft.network.chat.Component;

/** One of a few words side by side. */
final class Segments extends AbstractWidget {
    private final List<Component> words;
    private final IntConsumer set;
    private int chosen;

    Segments(List<Component> words, int chosen, IntConsumer set) {
        super(0, 0, words.stream().mapToInt(w -> Ui.font().width(w) + 14).sum() + 4, 18, words.get(chosen));
        this.words = words;
        this.chosen = chosen;
        this.set = set;
    }

    Segments at(int x, int y) {
        this.setPosition(x, y);
        return this;
    }

    /** Shows it, without telling anybody. */
    void show(int index) {
        this.chosen = index;
        this.setMessage(this.words.get(index));
    }

    private void choose(int index) {
        if (index != this.chosen) {
            this.show(index);
            this.set.accept(index);
        }
    }

    private int at(double mouseX) {
        double x = mouseX - this.getX() - 2;
        for (int i = 0; i < this.words.size(); i++) {
            x -= Ui.font().width(this.words.get(i)) + 14;
            if (x < 0) {
                return i;
            }
        }
        return this.words.size() - 1;
    }

    @Override
    public void onClick(double mouseX, double mouseY) {
        this.choose(this.at(mouseX));
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (CommonInputs.selected(key)) {
            this.playDownSound(Minecraft.getInstance().getSoundManager());
            this.choose((this.chosen + 1) % this.words.size());
            return true;
        }
        return false;
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partial) {
        Ui.box(g, this.getX(), this.getY(), this.width, this.height, 5, Ui.FIELD, this.isFocused() ? Ui.ACCENT : Ui.LINE);
        int x = this.getX() + 2;
        for (int i = 0; i < this.words.size(); i++) {
            int width = Ui.font().width(this.words.get(i)) + 14;
            boolean hot = this.isHovered() && this.at(mouseX) == i;
            if (i == this.chosen) {
                Ui.round(g, x, this.getY() + 2, width, this.height - 4, 4, Ui.tone(0xFF453A62));
            }
            Ui.text(g, this.words.get(i), x + 7, this.getY() + 5, i == this.chosen || hot ? Ui.TEXT : Ui.MUTED);
            x += width;
        }
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, this.getMessage());
    }
}
