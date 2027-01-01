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

    private Popup list() {
        int width = Math.max(this.getWidth(), this.choices.stream().mapToInt(c -> Ui.font().width(c.name())).max().orElse(0) + 36);
        return Popup.of(this, Math.max(4, this.getX() + this.getWidth() - width), width, ROW, this.choices.size());
    }

    void choose(double mouseX, double mouseY) {
        int row = this.list().at(mouseX, mouseY);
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
        Popup list = this.list();
        int hot = list.at(mouseX, mouseY);
        this.chosen = hot < 0 ? this.chosen : hot;
        list.draw(g, this.chosen, (i, y) -> {
            Choice choice = this.choices.get(i);
            choice.picture().draw(g, list.left() + 6, y + 2);
            Ui.text(g, choice.name(), list.left() + 27, y + 6, list.width() - 32, choice.on().getAsBoolean() ? Ui.GOLD : Ui.TEXT);
        });
    }
}
