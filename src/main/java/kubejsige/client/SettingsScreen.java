package kubejsige.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import kubejsige.client.Ui.Icon;
import kubejsige.client.UiButton.Style;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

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
        int code = 58;
        int third = (this.panelWidth - 20 - code - 3 * 8) / 3;
        this.hex = new Input(null, code, Component.translatable("kubejsige.hex")).at(this.left + 10, y + 6);
        this.hex.setTooltip(Tooltip.create(Component.translatable("kubejsige.hex")));
        this.hex.setMaxLength(7);
        this.hex.setFilter(text -> text.matches("#?[0-9a-fA-F]{0,6}"));
        this.hex.setValue(hex());
        this.hex.setResponder(text -> {
            String digits = text.replace("#", "");
            if (digits.length() == 6 && !text.equalsIgnoreCase(hex())) {
                Backdrop.color(Integer.parseInt(digits, 16));
            }
        });
        this.addRenderableWidget(this.hex);
        int x = this.left + 10 + code + 8;
        this.addRenderableWidget(new Slider(x, y, third, "kubejsige.red", Backdrop.RED, 0, 255, 0xFFE5484D, this::mixed));
        this.addRenderableWidget(new Slider(x + third + 8, y, third, "kubejsige.green", Backdrop.GREEN, 0, 255, 0xFF3FB868, this::mixed));
        this.addRenderableWidget(new Slider(x + 2 * (third + 8), y, third, "kubejsige.blue", Backdrop.BLUE, 0, 255, 0xFF4C86F0, this::mixed));
        int half = (this.panelWidth - 28) / 2;
        this.addRenderableWidget(new Slider(this.left + 10, y + 32, half, "kubejsige.panel", Backdrop.PANEL, 30, 100, Ui.ACCENT, Backdrop::paint));
        this.darkness = this.addRenderableWidget(new Slider(this.left + 18 + half, y + 32, half, "kubejsige.darkness", Backdrop.DARKNESS, 0, 100, Ui.ACCENT, Backdrop::paint));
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

    private static String hex() {
        return String.format("#%06X", Backdrop.color() & 0xFFFFFF);
    }

    /** One of the three parts of the color was moved. */
    private void mixed() {
        Backdrop.own();
        this.hex.setValue(hex());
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
