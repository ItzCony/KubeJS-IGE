package kubejsige.client;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import java.util.function.Supplier;
import kubejsige.client.ChoiceModal.Choice;
import kubejsige.client.Ui.Icon;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** A button that opens its few choices right under it. The screen draws them over everything and asks them first. */
final class Dropdown extends UiButton {
    /** More of them belong into a {@link ChoiceModal}, which can search. As many fit on the smallest screen. */
    static final int MOST = 11;
    private static final int ROW = 20;

    private final EditScreen screen;
    private final Supplier<List<Choice>> supplier;
    private List<Choice> choices = List.of();
    private int chosen;

    Dropdown(EditScreen screen, Component label, boolean labeled, Supplier<List<Choice>> choices) {
        super(Style.PLAIN, Icon.DOWN, label, labeled, () -> {});
        this.screen = screen;
        this.supplier = choices;
    }

    @Override
    public void onPress() {
        this.choices = this.supplier.get();
        this.chosen = Math.max(0, this.choices.stream().map(c -> c.on().getAsBoolean()).toList().indexOf(true));
        this.screen.show(this);
    }

    private int listWidth() {
        return Math.max(this.getWidth(), this.choices.stream().mapToInt(c -> Ui.font().width(c.name())).max().orElse(0) + 36);
    }

    private int listLeft() {
        return Math.max(4, this.getX() + this.getWidth() - this.listWidth());
    }

    /** Under the button, or above it, or where it fits. */
    private int listTop() {
        int height = this.choices.size() * ROW + 6;
        int below = this.getY() + this.getHeight() + 2;
        int above = this.getY() - 2 - height;
        int lowest = Minecraft.getInstance().getWindow().getGuiScaledHeight() - 4 - height;
        return below <= lowest ? below : above >= 4 ? above : Math.max(4, lowest);
    }

    private int rowAt(double mouseX, double mouseY) {
        int row = (int) Math.floor((mouseY - this.listTop() - 3) / ROW);
        return mouseX >= this.listLeft() && mouseX < this.listLeft() + this.listWidth() && row >= 0 && row < this.choices.size() ? row : -1;
    }

    void choose(double mouseX, double mouseY) {
        int row = this.rowAt(mouseX, mouseY);
        if (row >= 0) {
            this.playDownSound(Minecraft.getInstance().getSoundManager());
            this.choices.get(row).action().run();
        }
    }

    /** @return whether it stays open */
    boolean press(int key) {
        switch (key) {
            case InputConstants.KEY_DOWN -> this.chosen = (this.chosen + 1) % this.choices.size();
            case InputConstants.KEY_UP -> this.chosen = (this.chosen + this.choices.size() - 1) % this.choices.size();
            case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> {
                this.choices.get(this.chosen).action().run();
                return false;
            }
            default -> {
                return key != InputConstants.KEY_ESCAPE && key != InputConstants.KEY_TAB;
            }
        }
        return true;
    }

    void drawList(GuiGraphics g, int mouseX, int mouseY) {
        int hot = this.rowAt(mouseX, mouseY);
        this.chosen = hot < 0 ? this.chosen : hot;
        int left = this.listLeft();
        int top = this.listTop();
        int width = this.listWidth();
        g.pose().pushPose();
        g.pose().translate(0.0F, 0.0F, 300.0F);
        Ui.box(g, left, top, width, this.choices.size() * ROW + 6, 5, Ui.RAISED, Ui.ACCENT);
        for (int i = 0; i < this.choices.size(); i++) {
            Choice choice = this.choices.get(i);
            int y = top + 3 + i * ROW;
            if (i == this.chosen) {
                Ui.round(g, left + 3, y, width - 6, ROW, 4, Ui.tone(0xFF4B3F6B));
            }
            choice.picture().draw(g, left + 6, y + 2);
            Ui.text(g, choice.name(), left + 27, y + 6, width - 32, choice.on().getAsBoolean() ? Ui.GOLD : Ui.TEXT);
        }
        g.pose().popPose();
    }
}
