package kubejsige.client;

import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import kubejsige.client.Ui.Icon;

/** Chooses one of some things, or switches any of them on and off. */
class ChoiceModal extends Modal {
    private static final int ROW = 24;

    interface Picture {
        void draw(GuiGraphics g, int x, int y);
    }

    record Choice(Component name, @Nullable Component detail, Picture picture, BooleanSupplier on, Runnable action) {}

    private List<Choice> choices;
    /** Stays open until it is closed. */
    private final boolean many;
    private List<Choice> found;
    private String filter = "";

    ChoiceModal(Component title, List<Choice> choices, boolean many) {
        super(title);
        this.choices = choices;
        this.found = choices;
        this.many = many;
    }

    @Override
    protected void init() {
        boolean search = this.choices.size() > 20;
        int wide = Math.min(420, this.width - 16);
        int columns = Math.max(1, (wide - 20) / this.column());
        this.middle(wide, HEAD + (search ? 24 : 0) + (this.choices.size() + columns - 1) / columns * ROW + 12 + this.foot());
        int y = this.top + HEAD;
        if (search) {
            Input box = new Input(Icon.SEARCH, this.panelWidth - 20, Component.translatable("kubejsige.search")).at(this.left + 10, y);
            box.setHint(Component.translatable("kubejsige.search"));
            box.setValue(this.filter);
            box.setResponder(text -> {
                this.filter = text;
                String wanted = text.toLowerCase(Locale.ROOT).trim();
                this.found = this.choices.stream().filter(c -> (c.name().getString() + " " + (c.detail() == null ? "" : c.detail().getString()))
                        .toLowerCase(Locale.ROOT).contains(wanted)).toList();
            });
            this.addRenderableWidget(box);
            this.setInitialFocus(box);
            y += 24;
        }
        this.addRenderableWidget(new Rows(this.left + 10, y, this.panelWidth - 16, this.top + this.panelHeight - 8 - this.foot() - y, columns));
    }

    /** The least width of a column. */
    protected int column() {
        return 125;
    }

    /** Room under the choices. */
    protected int foot() {
        return 0;
    }

    /** Other choices instead of these. */
    protected void show(List<Choice> choices) {
        this.choices = choices;
        this.found = choices;
        this.filter = "";
        this.rebuildWidgets();
    }

    private final class Rows extends Pane {
        private final int columns;

        private Rows(int x, int y, int w, int h, int columns) {
            super(x, y, w, h, ChoiceModal.this.title);
            this.columns = columns;
        }

        private int cell() {
            return this.scroll.room() / this.columns;
        }

        private int at(double x, double y) {
            int column = (int) (x / this.cell());
            int index = (int) (y / ROW) * this.columns + column;
            return x < 0 || y < 0 || column >= this.columns || index >= ChoiceModal.this.found.size() ? -1 : index;
        }

        @Override
        protected void draw(GuiGraphics g, int top, int mouseX, int mouseY) {
            List<Choice> found = ChoiceModal.this.found;
            this.scroll.content((found.size() + this.columns - 1) / this.columns * ROW);
            int hot = this.at(mouseX - this.getX(), mouseY - top);
            for (int i = 0; i < found.size(); i++) {
                int x = this.getX() + i % this.columns * this.cell();
                int y = top + i / this.columns * ROW;
                if (y + ROW < this.getY() || y > this.getY() + this.height) {
                    continue;
                }
                Choice choice = found.get(i);
                boolean on = choice.on().getAsBoolean();
                int width = this.cell() - 4;
                Ui.box(g, x, y, width, ROW - 4, 5, on ? Ui.tone(0xFF3A2F58) : i == hot ? Ui.RAISED : Ui.CARD, on || i == hot ? Ui.ACCENT : Ui.LINE);
                choice.picture().draw(g, x + 3, y + 2);
                Ui.text(g, choice.name(), x + 23, y + 6, width - 27, Ui.TEXT);
                int name = ChoiceModal.this.font.width(choice.name());
                if (choice.detail() != null) {
                    int room = Math.min(width - 34 - name, ChoiceModal.this.font.width(choice.detail()));
                    Ui.text(g, choice.detail(), x + width - 5 - room, y + 6, room, Ui.tone(0xFF7F769A));
                    if (i == hot && name + ChoiceModal.this.font.width(choice.detail()) > width - 34) {
                        Ui.tooltip(choice.name(), choice.detail());
                    }
                } else if (i == hot && name > width - 27) {
                    Ui.tooltip(choice.name());
                }
            }
        }

        @Override
        protected boolean press(double x, double y, int button) {
            int index = this.at(x, y);
            if (index < 0) {
                return false;
            }
            Choice choice = ChoiceModal.this.found.get(index);
            if (!ChoiceModal.this.many) {
                ChoiceModal.this.onClose();
            }
            choice.action().run();
            return true;
        }
    }
}
