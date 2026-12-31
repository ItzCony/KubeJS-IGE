package kubejsige.client;

import java.util.List;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import kubejsige.client.Ui.Icon;

/** What the screens share: the background, one panel on it, and a note at the bottom that goes away by itself. */
abstract class EditorScreen extends Screen {
    protected int left;
    protected int top;
    protected int panelWidth;
    protected int panelHeight;
    private Component note = Component.empty();
    private boolean bad;
    private long until;

    EditorScreen(Component title) {
        super(title);
        Backdrop.paint();
    }

    protected void panel(int left, int top, int width, int height) {
        this.left = left;
        this.top = top;
        this.panelWidth = width;
        this.panelHeight = height;
    }

    void fail(Component text) {
        this.note = text;
        this.bad = true;
        this.until = Util.getMillis() + 12000L;
    }

    void done(Component text) {
        this.note = text;
        this.bad = false;
        this.until = Util.getMillis() + 4000L;
    }

    protected void hideNote() {
        this.until = 0L;
    }

    protected void backdrop(GuiGraphics g, float partial) {
        this.renderBlurredBackground(partial);
        g.fill(0, 0, this.width, this.height, 0x900C0912);
    }

    /** The panel itself, which the player may have painted. */
    protected void drawFrame(GuiGraphics g, int x, int y, int w, int h) {
        Backdrop.draw(g, x, y, w, h);
    }

    /** Where the note ends. */
    protected int noteBottom() {
        return this.top + this.panelHeight - 8;
    }

    /** On the panel, under the widgets. */
    protected abstract void drawPanel(GuiGraphics g, int mouseX, int mouseY);

    /** Over the widgets, under the note. */
    protected void drawOver(GuiGraphics g, int mouseX, int mouseY, float partial) {}

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partial) {
        g.flush();
        this.backdrop(g, partial);
        this.drawFrame(g, this.left, this.top, this.panelWidth, this.panelHeight);
        this.drawPanel(g, mouseX, mouseY);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        super.render(g, mouseX, mouseY, partial);
        this.drawOver(g, mouseX, mouseY, partial);
        long rest = this.until - Util.getMillis();
        if (rest > 0) {
            List<FormattedCharSequence> lines = this.font.split(this.note, Math.min(300, this.panelWidth - 50));
            lines = lines.subList(0, Math.min(4, lines.size())); // errors of codecs can be long, the log of the server has them whole
            int width = lines.stream().mapToInt(this.font::width).max().orElse(0) + 28;
            int height = lines.size() * 10 + 10;
            int x = this.left + (this.panelWidth - width) / 2;
            int y = this.noteBottom() - height + (int) Math.max(0, 6 - rest / 20);
            g.pose().pushPose();
            g.pose().translate(0.0F, 0.0F, 500.0F);
            int color = this.bad ? Ui.RED : Ui.GREEN;
            Ui.box(g, x, y, width, height, 6, Ui.mix(Ui.PANEL, color, 0.14F), Ui.mix(Ui.PANEL, color, 0.6F));
            Ui.icon(g, this.bad ? Icon.WARN : Icon.CHECK, x + 7, y + height / 2 - 5, 10, color);
            for (int i = 0; i < lines.size(); i++) {
                g.drawString(this.font, lines.get(i), x + 21, y + 6 + i * 10, Ui.TEXT, false);
            }
            g.pose().popPose();
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false; // the server of a single player has to answer
    }
}
