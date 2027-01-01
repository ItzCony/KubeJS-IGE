package kubejsige.client;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Stream;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import kubejsige.client.Ui.Icon;

/** Names of researches, found also by what the Thaumonomicon calls them. */
final class ResearchInput extends Input {
    private static final int ROW = 14;
    private static final int MOST = 6;

    private List<Thaum.Known> found = List.of();
    private int chosen;
    private boolean right = true;

    ResearchInput(int width, Component name, String value, Consumer<String> set) {
        super(null, width, name);
        this.after = 20;
        this.setValue(value);
        this.moveCursorToStart(false);
        this.check(value);
        this.setResponder(text -> {
            set.accept(text);
            this.check(text);
            this.find(text);
        });
    }

    private static String[] names(String text) {
        return text.split("&&|\\|\\|", -1);
    }

    private void check(String text) {
        this.right = text.isEmpty() || Stream.of(names(text)).allMatch(Thaum::isResearch);
    }

    private void find(String text) {
        String[] names = names(text);
        String name = names[names.length - 1].trim();
        this.chosen = 0;
        this.found = name.isEmpty() ? List.of() : Thaum.research(name, MOST);
    }

    private void take(int index) {
        String text = this.getValue();
        String[] names = names(text);
        this.setValue(text.substring(0, text.length() - names[names.length - 1].length()) + this.found.get(index).key());
        this.moveCursorToEnd(false);
        this.found = List.of();
    }

    boolean open() {
        return this.isFocused() && !this.found.isEmpty();
    }

    void shut() {
        this.found = List.of();
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (this.open()) {
            switch (key) {
                case InputConstants.KEY_DOWN -> this.chosen = (this.chosen + 1) % this.found.size();
                case InputConstants.KEY_UP -> this.chosen = (this.chosen + this.found.size() - 1) % this.found.size();
                case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER, InputConstants.KEY_TAB -> this.take(this.chosen);
                default -> {
                    return super.keyPressed(key, scan, modifiers);
                }
            }
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override
    protected void decorate(GuiGraphics g, int mouseX, int mouseY) {
        if (!this.right) {
            Ui.icon(g, Icon.WARN, this.getX() + this.width - 15, this.getY() + 4, 10, Ui.GOLD);
        } else if (!this.getValue().isEmpty()) {
            Ui.icon(g, Icon.CHECK, this.getX() + this.width - 15, this.getY() + 4, 10, Ui.GREEN);
        }
    }

    // ------------------------------------------------------------------ the list under the field

    private Popup list() {
        return Popup.of(this, this.getX(), this.width, ROW, this.found.size());
    }

    boolean over(double mouseX, double mouseY) {
        return this.open() && this.list().at(mouseX, mouseY) >= 0;
    }

    boolean clickList(double mouseX, double mouseY) {
        if (!this.over(mouseX, mouseY)) {
            return false;
        }
        this.click();
        this.take(this.list().at(mouseX, mouseY));
        return true;
    }

    void drawList(GuiGraphics g, int mouseX, int mouseY) {
        if (!this.open()) {
            return;
        }
        Popup list = this.list();
        int hot = list.at(mouseX, mouseY);
        list.draw(g, hot < 0 ? this.chosen : hot, (i, y) -> {
            Thaum.Known known = this.found.get(i);
            int key = Math.min(this.width / 2, Ui.font().width(known.key()));
            Ui.text(g, known.name(), this.getX() + 8, y + 3, this.width - key - 24, Ui.TEXT);
            Ui.text(g, Component.literal(known.key()), this.getX() + this.width - 8 - key, y + 3, key, Ui.MUTED);
        });
    }
}
