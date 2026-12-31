package kubejsige.client;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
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

    /** Above it where there is no room below. */
    private int listTop() {
        int height = this.found.size() * ROW + 6;
        int below = this.getY() + this.height + 2;
        return below + height > Minecraft.getInstance().getWindow().getGuiScaledHeight() - 4 ? this.getY() - height - 2 : below;
    }

    private int rowAt(double mouseX, double mouseY) {
        int row = (int) Math.floor((mouseY - this.listTop() - 3) / ROW);
        return mouseX >= this.getX() && mouseX < this.getX() + this.width && row >= 0 && row < this.found.size() ? row : -1;
    }

    boolean over(double mouseX, double mouseY) {
        return this.open() && this.rowAt(mouseX, mouseY) >= 0;
    }

    boolean clickList(double mouseX, double mouseY) {
        if (!this.over(mouseX, mouseY)) {
            return false;
        }
        this.click();
        this.take(this.rowAt(mouseX, mouseY));
        return true;
    }

    void drawList(GuiGraphics g, int mouseX, int mouseY) {
        if (!this.open()) {
            return;
        }
        int hot = this.rowAt(mouseX, mouseY);
        g.pose().pushPose();
        g.pose().translate(0.0F, 0.0F, 300.0F);
        int top = this.listTop();
        Ui.box(g, this.getX(), top, this.width, this.found.size() * ROW + 6, 5, Ui.RAISED, Ui.ACCENT);
        for (int i = 0; i < this.found.size(); i++) {
            int y = top + 3 + i * ROW;
            if (i == hot || hot < 0 && i == this.chosen) {
                Ui.round(g, this.getX() + 3, y, this.width - 6, ROW, 4, Ui.tone(0xFF4B3F6B));
            }
            Component name = this.found.get(i).name();
            int key = Math.min(this.width / 2, Ui.font().width(this.found.get(i).key()));
            Ui.text(g, name, this.getX() + 8, y + 3, this.width - key - 24, Ui.TEXT);
            Ui.text(g, Component.literal(this.found.get(i).key()), this.getX() + this.width - 8 - key, y + 3, key, Ui.MUTED);
        }
        g.pose().popPose();
    }
}
