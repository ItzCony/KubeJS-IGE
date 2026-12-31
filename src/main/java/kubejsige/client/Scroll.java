package kubejsige.client;

import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;

/** A window onto something higher, which glides. */
final class Scroll {
    int x;
    int y;
    int w;
    int h;
    private int content;
    private double target;
    private double now;
    private long last;
    /** How far below its top the bar is held, or less than nothing. */
    private double held = -1.0;

    void area(int x, int y, int w, int h) {
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
    }

    void content(int height) {
        this.content = height;
        this.to(this.target);
    }

    int max() {
        return Math.max(0, this.content - this.h);
    }

    /** The room beside the bar. */
    int room() {
        return this.w - 6;
    }

    double target() {
        return this.target;
    }

    void to(double target) {
        this.target = Mth.clamp(target, 0.0, this.max());
    }

    void jump(double target) {
        this.to(target);
        this.now = this.target;
    }

    void show(int top, int height) {
        this.to(Math.min(Math.max(this.target, top + height - this.h), top));
    }

    int offset() {
        return (int) Math.round(this.now);
    }

    boolean over(double mouseX, double mouseY) {
        return Ui.inside(mouseX, mouseY, this.x, this.y, this.w, this.h);
    }

    void begin(GuiGraphics g) {
        long time = Util.getMillis();
        this.now = Mth.clamp(Mth.lerp(1.0 - Math.exp((this.last - time) / 60.0), this.now, this.target), 0.0, this.max());
        this.last = time;
        g.enableScissor(this.x, this.y, this.x + this.w, this.y + this.h);
    }

    void end(GuiGraphics g, int mouseX, int mouseY) {
        g.disableScissor();
        if (this.max() > 0) {
            boolean hot = this.held >= 0 || this.over(mouseX, mouseY) && mouseX >= this.x + this.w - 6;
            Ui.round(g, this.x + this.w - 3, this.barTop(), 3, this.barHeight(), 1.5F, hot ? Ui.ACCENT : Ui.tone(0xFF4A4064));
        }
    }

    private float barHeight() {
        return Math.max(16.0F, this.h * (float) this.h / this.content);
    }

    private float barTop() {
        return this.y + (float) (this.now / this.max()) * (this.h - this.barHeight());
    }

    boolean scrolled(double mouseX, double mouseY, double turned) {
        if (!this.over(mouseX, mouseY) || this.max() == 0) {
            return false;
        }
        this.to(this.target - turned * 36.0);
        return true;
    }

    /** @return whether the bar was taken */
    boolean grab(double mouseX, double mouseY) {
        if (this.max() == 0 || !this.over(mouseX, mouseY) || mouseX < this.x + this.w - 6) {
            return false;
        }
        double from = mouseY - this.barTop();
        this.held = from >= 0 && from < this.barHeight() ? from : this.barHeight() / 2.0;
        this.drag(mouseY);
        return true;
    }

    boolean drag(double mouseY) {
        if (this.held < 0) {
            return false;
        }
        this.jump((mouseY - this.held - this.y) / (this.h - this.barHeight()) * this.max());
        return true;
    }

    boolean release() {
        boolean was = this.held >= 0;
        this.held = -1.0;
        return was;
    }
}
