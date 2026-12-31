package kubejsige.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.Arrays;
import java.util.List;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.inventory.InventoryMenu;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.fluids.FluidStack;
import org.joml.Matrix4f;
import kubejsige.KubeJsIge;

/** The colors and shapes all the screens are made of. */
final class Ui {
    /** The panel as it comes, and the text on it. */
    private static final int DARK = 0xFF17131F;
    private static final int PALE = 0xFFF0ECF9;
    static final int ACCENT = 0xFF9466F5;
    static final int ACCENT_DARK = 0xFF7446D8;
    static int PANEL;
    static int CARD;
    static int RAISED;
    static int FIELD;
    static int LINE;
    static int TEXT;
    static int MUTED;
    static int GOLD;
    static int GREEN;
    static int RED;
    /** 1 on the panel as it comes, less where the text stands out less. */
    private static float contrast;

    static {
        paint(DARK, 1.0F);
    }

    /**
     * Chooses all colors after the one of the panel.
     *
     * @param solid how much the cards cover what is under them
     */
    static void paint(int panel, float solid) {
        PANEL = panel;
        boolean pale = contrast(panel, PALE) >= contrast(panel, DARK);
        TEXT = pale ? PALE : DARK;
        if (contrast(panel, TEXT) < 7.0F) { // neither stands out, so the most there is
            TEXT = pale ? 0xFFFFFFFF : 0xFF000000;
        }
        contrast = Math.min(pale ? 1.0F : 0.8F, contrast(panel, TEXT) / contrast(DARK, PALE));
        CARD = alpha(tone(0xFF211C2D), solid);
        RAISED = tone(0xFF2E273F);
        FIELD = alpha(tone(0xFF110E18), solid);
        LINE = tone(0xFF393150);
        MUTED = tone(0xFF9D95B5);
        float shade = pale ? 0.0F : 0.55F;
        GOLD = mix(0xFFFFC857, 0xFF000000, shade);
        GREEN = mix(0xFF62D58B, 0xFF000000, shade);
        RED = mix(0xFFFF6B72, 0xFF000000, shade);
    }

    /** A gray of the dark panel moved to the chosen one: as far from the panel to the text as it was there. */
    static int tone(int gray) {
        if (PANEL == DARK) {
            return gray;
        }
        float far = (light(gray) - light(DARK)) / (light(PALE) - light(DARK));
        if (far < 0.0F) {
            return mix(PANEL, light(TEXT) > 0.5F ? 0xFF000000 : 0xFFFFFFFF, 0.3F);
        }
        // words have to be read also where even the text itself stands out less
        return mix(PANEL, TEXT, far < 0.35F ? far : 1.0F - (1.0F - far) * contrast);
    }

    private static float light(int color) {
        return (0.299F * FastColor.ARGB32.red(color) + 0.587F * FastColor.ARGB32.green(color) + 0.114F * FastColor.ARGB32.blue(color)) / 255.0F;
    }

    /** From 1 to 21, as the WCAG counts it. */
    static float contrast(int a, int b) {
        double one = luminance(a) + 0.05;
        double other = luminance(b) + 0.05;
        return (float) (Math.max(one, other) / Math.min(one, other));
    }

    private static double luminance(int color) {
        return 0.2126 * linear(FastColor.ARGB32.red(color)) + 0.7152 * linear(FastColor.ARGB32.green(color)) + 0.0722 * linear(FastColor.ARGB32.blue(color));
    }

    private static double linear(int part) {
        double value = part / 255.0;
        return value <= 0.04045 ? value / 12.92 : Math.pow((value + 0.055) / 1.055, 2.4);
    }

    /** In the order of tools/icons.py, which draws them. */
    enum Icon { BACK, PLUS, MINUS, CLOSE, SEARCH, COPY, OFF, UNDO, TRASH, CHECK, RELOAD, WARN, DOWN, SHUFFLE, SPARK, ARROW, GEAR, EXPORT, PICTURE, EYE, EYE_OFF, TAG, EDIT, SCRIPT }

    private static final ResourceLocation ICONS = ResourceLocation.fromNamespaceAndPath(KubeJsIge.MODID, "textures/gui/icons.png");

    /** From 0 to 1 and back in a moment, for what lights up under the mouse. */
    static final class Fade {
        private float value = -1.0F;
        private long last;

        float to(boolean on) {
            long now = Util.getMillis();
            float step = (now - this.last) / 120.0F;
            this.last = now;
            this.value = this.value < 0.0F ? (on ? 1.0F : 0.0F) : Mth.clamp(this.value + (on ? step : -step), 0.0F, 1.0F);
            return this.value;
        }
    }

    static Font font() {
        return Minecraft.getInstance().font;
    }

    static int mix(int from, int to, float part) {
        return FastColor.ARGB32.lerp(part, from, to);
    }

    static int alpha(int color, float alpha) {
        return FastColor.ARGB32.color(Math.round(FastColor.ARGB32.alpha(color) * alpha), color);
    }

    // ------------------------------------------------------------------ shapes

    static void round(GuiGraphics g, float x, float y, float w, float h, float radius, int color) {
        round(g, x, y, w, h, radius, color, color);
    }

    /** A rectangle with smooth corners, drawn by rows of real pixels. */
    static void round(GuiGraphics g, float x, float y, float w, float h, float radius, int top, int bottom) {
        float px = 1.0F / (float) Minecraft.getInstance().getWindow().getGuiScale();
        int rows = Math.round(Math.min(radius, Math.min(w, h) / 2.0F) / px);
        Matrix4f pose = g.pose().last().pose();
        VertexConsumer buffer = g.bufferSource().getBuffer(RenderType.gui());
        for (int i = 0; i < rows; i++) {
            double inset = inset(rows, i);
            int whole = Mth.ceil(inset);
            float edge = (float) (whole - inset);
            for (float at : new float[] {i * px, h - (i + 1) * px}) {
                int color = mix(top, bottom, at / h);
                quad(pose, buffer, x + whole * px, y + at, x + w - whole * px, y + at + px, color, color);
                int soft = alpha(color, edge);
                quad(pose, buffer, x + (whole - 1) * px, y + at, x + whole * px, y + at + px, soft, soft);
                quad(pose, buffer, x + w - whole * px, y + at, x + w - (whole - 1) * px, y + at + px, soft, soft);
            }
        }
        quad(pose, buffer, x, y + rows * px, x + w, y + h - rows * px, mix(top, bottom, rows * px / h), mix(top, bottom, 1.0F - rows * px / h));
        g.flush();
    }

    /** How far from the side a round corner begins in one of its rows. */
    private static double inset(int rows, int row) {
        double up = rows - row - 0.5;
        return rows - Math.sqrt(rows * (double) rows - up * up);
    }

    /** The width of a thin border. */
    private static float border() {
        float scale = (float) Minecraft.getInstance().getWindow().getGuiScale();
        return Math.max(1, Math.round(scale / 2.0F)) / scale;
    }

    /** A thin border alone, around what is seen through. */
    static void ring(GuiGraphics g, float x, float y, float w, float h, float radius, int color) {
        float px = 1.0F / (float) Minecraft.getInstance().getWindow().getGuiScale();
        int rows = Math.round(Math.min(radius, Math.min(w, h) / 2.0F) / px);
        int thick = Math.round(border() / px);
        Matrix4f pose = g.pose().last().pose();
        VertexConsumer buffer = g.bufferSource().getBuffer(RenderType.gui());
        for (int i = 0; i < rows; i++) {
            double inset = inset(rows, i);
            int whole = Mth.ceil(inset);
            int soft = alpha(color, (float) (whole - inset));
            float from = whole * px;
            float to = i < thick ? w / 2.0F : (float) (thick + inset(rows - thick, i - thick)) * px;
            for (float at : new float[] {y + i * px, y + h - (i + 1) * px}) {
                quad(pose, buffer, x + from - px, at, x + from, at + px, soft, soft);
                quad(pose, buffer, x + from, at, x + to, at + px, color, color);
                quad(pose, buffer, x + w - to, at, x + w - from, at + px, color, color);
                quad(pose, buffer, x + w - from, at, x + w - from + px, at + px, soft, soft);
            }
        }
        quad(pose, buffer, x, y + rows * px, x + thick * px, y + h - rows * px, color, color);
        quad(pose, buffer, x + w - thick * px, y + rows * px, x + w, y + h - rows * px, color, color);
        g.flush();
    }

    private static void quad(Matrix4f pose, VertexConsumer buffer, float x1, float y1, float x2, float y2, int top, int bottom) {
        buffer.addVertex(pose, x1, y1, 0.0F).setColor(top);
        buffer.addVertex(pose, x1, y2, 0.0F).setColor(bottom);
        buffer.addVertex(pose, x2, y2, 0.0F).setColor(bottom);
        buffer.addVertex(pose, x2, y1, 0.0F).setColor(top);
    }

    /** With a thin border. */
    static void box(GuiGraphics g, float x, float y, float w, float h, float radius, int fill, int line) {
        float border = border();
        if (FastColor.ARGB32.alpha(fill) < 255) {
            ring(g, x, y, w, h, radius, line);
        } else {
            round(g, x, y, w, h, radius, line);
        }
        round(g, x + border, y + border, w - 2 * border, h - 2 * border, radius - border, fill);
    }

    /** What lies above everything else. */
    static void panel(GuiGraphics g, int x, int y, int w, int h) {
        shadow(g, x, y, w, h);
        box(g, x, y, w, h, 7, PANEL, LINE);
    }

    static void shadow(GuiGraphics g, int x, int y, int w, int h) {
        for (int i = 6; i > 0; i--) {
            round(g, x - i, y - i + 2, w + 2 * i, h + 2 * i, 7 + i, 0x14000000);
        }
    }

    static void circle(GuiGraphics g, float x, float y, float radius, int color) {
        Matrix4f pose = g.pose().last().pose();
        VertexConsumer buffer = g.bufferSource().getBuffer(RenderType.gui());
        int parts = 72;
        for (int i = 0; i < parts; i++) {
            for (int k = 0; k < 4; k++) { // outside, inside, inside of the next, outside of the next
                float angle = (i + (k >= 2 ? 1 : 0)) * Mth.TWO_PI / parts;
                float r = radius + (k == 0 || k == 3 ? 0.5F : -0.5F);
                buffer.addVertex(pose, x + r * Mth.cos(angle), y + r * Mth.sin(angle), 0.0F).setColor(color);
            }
        }
        g.flush();
    }

    static void icon(GuiGraphics g, Icon icon, int x, int y, int size, int color) {
        g.setColor(FastColor.ARGB32.red(color) / 255.0F, FastColor.ARGB32.green(color) / 255.0F, FastColor.ARGB32.blue(color) / 255.0F,
                FastColor.ARGB32.alpha(color) / 255.0F);
        RenderSystem.enableBlend();
        g.blit(ICONS, x, y, size, size, icon.ordinal() * 32, 0, 32, 32, Icon.values().length * 32, 32);
        g.setColor(1.0F, 1.0F, 1.0F, 1.0F);
    }

    // ------------------------------------------------------------------ text and items

    static void text(GuiGraphics g, Component text, int x, int y, int color) {
        g.drawString(font(), text, x, y, color, false);
    }

    /** Cut off with dots where it does not fit. */
    static void text(GuiGraphics g, Component text, int x, int y, int room, int color) {
        if (font().width(text) <= room) {
            text(g, text, x, y, color);
        } else if (room > 8) {
            FormattedText cut = FormattedText.composite(font().substrByWidth(text, room - font().width("…")), Component.literal("…").withStyle(text.getStyle()));
            g.drawString(font(), Language.getInstance().getVisualOrder(cut), x, y, color, false);
        }
    }

    static void centered(GuiGraphics g, Component text, int x, int y, int room, int color) {
        text(g, text, x - Math.min(font().width(text), room) / 2, y, room, color);
    }

    /** A word on a tinted ground, @return its width. */
    static int pill(GuiGraphics g, Component text, int right, int y, int color) {
        int width = font().width(text) + 8;
        round(g, right - width, y, width, 12, 6, alpha(color, 0.18F));
        text(g, text, right - width + 4, y + 2, color);
        return width;
    }

    static void item(GuiGraphics g, ItemStack stack, int x, int y, float scale) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0.0F);
        g.pose().scale(scale, scale, 1.0F);
        g.renderItem(stack, 0, 0);
        g.pose().popPose();
    }

    static void fluid(GuiGraphics g, FluidStack stack, int x, int y) {
        IClientFluidTypeExtensions look = IClientFluidTypeExtensions.of(stack.getFluid());
        ResourceLocation still = look.getStillTexture(stack);
        if (still != null) {
            int tint = look.getTintColor(stack);
            g.blit(x, y, 0, 16, 16, Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(still),
                (tint >> 16 & 255) / 255.0F, (tint >> 8 & 255) / 255.0F, (tint & 255) / 255.0F, 1.0F);
        }
    }

    static ItemStack stack(String id) {
        return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)));
    }

    static void tooltip(List<Component> lines) {
        Minecraft.getInstance().screen.setTooltipForNextRenderPass(lines.stream().map(Component::getVisualOrderText).toList());
    }

    static void tooltip(Component... lines) {
        tooltip(Arrays.asList(lines));
    }

    static boolean inside(double mouseX, double mouseY, int x, int y, int w, int h) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }

    private Ui() {}
}
