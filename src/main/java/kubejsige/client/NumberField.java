package kubejsige.client;

import java.math.BigDecimal;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import kubejsige.client.Ui.Icon;

/** A number to type, to step by its buttons or, once it is chosen, to turn by the wheel. Shift steps by ten. */
final class NumberField extends Input {
    interface Lead {
        void draw(GuiGraphics g, int x, int y, boolean some);
    }

    @Nullable private final Lead lead;
    private BigDecimal step;
    private final BigDecimal min;

    /** @param set gets null when the field is empty */
    NumberField(int width, Component name, @Nullable Lead lead, String value, boolean decimal, int min, int digits, Consumer<BigDecimal> set) {
        super(null, width, name);
        this.lead = lead;
        this.step = decimal ? new BigDecimal("0.1") : BigDecimal.ONE;
        this.min = BigDecimal.valueOf(min);
        this.before = lead == null ? 6 : 22;
        this.after = 28;
        this.setFilter(text -> text.matches(decimal ? "-?\\d{0," + digits + "}\\.?\\d{0,8}" : "-?\\d{0," + digits + "}"));
        this.setValue(value);
        this.moveCursorToStart(false); // shows the beginning
        this.setResponder(text -> set.accept(number(text)));
    }

    /** Null as long as only a sign or a point is there. */
    @Nullable
    private static BigDecimal number(String text) {
        return text.matches(".*\\d.*") ? new BigDecimal(text) : null;
    }

    NumberField step(BigDecimal step) {
        this.step = step;
        return this;
    }

    private void step(int steps) {
        String text = this.getValue();
        BigDecimal now = number(text) == null ? BigDecimal.ZERO : number(text);
        this.setValue(now.add(this.step.multiply(BigDecimal.valueOf(steps * (Screen.hasShiftDown() ? 10L : 1L)))).max(this.min).toPlainString());
    }

    /** -1 or 1 over a button, else 0. */
    private int button(double mouseX) {
        double fromRight = this.getX() + this.width - mouseX;
        return fromRight > 27 ? 0 : fromRight > 14 ? -1 : 1;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && this.clicked(mouseX, mouseY) && this.button(mouseX) != 0) {
            this.click();
            this.step(this.button(mouseX));
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double sideways, double turned) {
        if (!this.isFocused() || !this.isMouseOver(mouseX, mouseY) || turned == 0) {
            return false;
        }
        this.step(turned > 0 ? 1 : -1);
        return true;
    }

    @Override
    protected void decorate(GuiGraphics g, int mouseX, int mouseY) {
        boolean some = !this.getValue().isEmpty() && !this.getValue().equals("0");
        if (this.lead != null) {
            this.lead.draw(g, this.getX() + 3, this.getY() + 1, some);
        }
        int over = this.isHovered() ? this.button(mouseX) : 0;
        for (int side : new int[] {-1, 1}) {
            int x = this.getX() + this.width - (side < 0 ? 26 : 14);
            if (over == side) {
                Ui.round(g, x, this.getY() + 3, 12, 12, 3, Ui.tone(0xFF453A62));
            }
            Ui.icon(g, side < 0 ? Icon.MINUS : Icon.PLUS, x + 2, this.getY() + 5, 8, over == side ? Ui.TEXT : Ui.MUTED);
        }
        this.setTextColor(some ? Ui.TEXT : Ui.MUTED);
    }
}
