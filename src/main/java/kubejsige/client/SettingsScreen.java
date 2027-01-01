package kubejsige.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import kubejsige.client.Ui.Icon;
import kubejsige.client.UiButton.Style;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.common.ModConfigSpec;

/** Chooses the background of the editor. It is seen at once, on this window and around it. */
final class SettingsScreen extends ChoiceModal {
    private List<String> pictures = Backdrop.pictures();
    private int ticks;
    private Input hex;
    private Slider darkness;

    SettingsScreen() {
        super(Component.translatable("kubejsige.settings"), Backdrop.choices(), true);
    }

    @Override
    protected int foot() {
        return 134;
    }

    @Override
    protected void init() {
        super.init();
        int y = this.top + this.panelHeight - this.foot();
        this.hex = this.addRenderableWidget(Input.hex(Backdrop::color, Backdrop::color).at(this.left + 10, y + 6));
        int x = this.left + 10 + this.hex.getWidth() + 8;
        int third = (this.panelWidth - 20 - this.hex.getWidth() - 3 * 8) / 3;
        for (Slider part : Slider.rgb(third, Backdrop::color, color -> {
            Backdrop.color(color);
            this.hex.setValue(Input.hex(color));
        })) {
            part.setPosition(x, y);
            this.addRenderableWidget(part);
            x += third + 8;
        }
        int half = (this.panelWidth - 28) / 2;
        this.addRenderableWidget(new Slider(this.left + 10, y + 32, half, "kubejsige.panel", Backdrop.PANEL::get, value -> set(Backdrop.PANEL, value), 30, 100, Ui.ACCENT));
        this.darkness = this.addRenderableWidget(new Slider(this.left + 18 + half, y + 32, half, "kubejsige.darkness", Backdrop.DARKNESS::get, value -> set(Backdrop.DARKNESS, value), 0, 100, Ui.ACCENT));
        this.darkness.visible = Backdrop.isPicture();
        int boxes = y + 63;
        for (Checkbox box : List.of(new Checkbox(this.panelWidth - 20, "kubejsige.hide_with_recipe", Backdrop.HIDE_WITH_RECIPE),
                new Checkbox(this.panelWidth - 20, "kubejsige.skip_disabled", Backdrop.SKIP_DISABLED))) {
            box.setPosition(this.left + 10, boxes);
            this.addRenderableWidget(box);
            boxes += 18;
        }
        this.folder(this.left + 10, y + 106, Icon.PICTURE, "kubejsige.pictures", Backdrop.PICTURES);
        this.folder(this.left + 18 + half, y + 106, Icon.EXPORT, "kubejsige.exports", EditorClient.EXPORTS);
    }

    private static void set(ModConfigSpec.IntValue setting, int value) {
        setting.set(value);
        Backdrop.paint();
    }

    private void folder(int x, int y, Icon icon, String name, Path folder) {
        this.addRenderableWidget(new UiButton(Style.PLAIN, icon, Component.translatable(name), true, () -> {
            try {
                Files.createDirectories(folder);
                Util.getPlatform().openPath(folder);
            } catch (IOException e) {
                this.fail(Component.literal(e.toString()));
            }
        }).at(x, y));
    }

    /** Shows pictures that were put into the folder meanwhile. */
    @Override
    public void tick() {
        super.tick();
        if (++this.ticks % 20 == 0 && !this.pictures.equals(Backdrop.pictures())) {
            this.pictures = Backdrop.pictures();
            this.show(Backdrop.choices());
        }
    }

    /** Lets the panel below be seen. */
    @Override
    protected void backdrop(GuiGraphics g, float partial) {
        g.fill(0, 0, this.width, this.height, 0x300C0912);
    }

    @Override
    protected void drawPanel(GuiGraphics g, int mouseX, int mouseY) {
        super.drawPanel(g, mouseX, mouseY);
        this.darkness.visible = Backdrop.isPicture();
    }

    @Override
    public void removed() {
        super.removed();
        Backdrop.SPEC.save();
    }
}
