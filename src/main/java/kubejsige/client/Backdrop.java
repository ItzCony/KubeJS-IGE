package kubejsige.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import kubejsige.KubeJsIge;
import kubejsige.client.ChoiceModal.Choice;
import kubejsige.client.Ui.Icon;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.ModConfigSpec;
import org.joml.Matrix4f;

/** What the panel of the editor is painted with, as the player chose it in {@link SettingsScreen}. */
final class Backdrop {
    /** For what is not the script: pictures go in, exported recipes come out. */
    static final Path FOLDER = FMLPaths.GAMEDIR.get().resolve(KubeJsIge.MODID);
    static final Path PICTURES = FOLDER.resolve("backgrounds");
    private static final String DARK = "dark";
    private static final String OWN = "color";
    private static final int[] DARK_COLOR = {0xFF17131F, 0xFF17131F};
    /** The upper and the lower color. */
    private static final Map<String, int[]> COLORS = new LinkedHashMap<>();
    /** About what the darkened world behind the panel looks like. */
    private static final int WORLD = 0xFF3A3840;

    static {
        COLORS.put("violet", new int[] {0xFF5B3FA8, 0xFF1A1036});
        COLORS.put("ocean", new int[] {0xFF23709F, 0xFF0B1C30});
        COLORS.put("forest", new int[] {0xFF2F7D55, 0xFF0C2118});
        COLORS.put("ember", new int[] {0xFFAE4F33, 0xFF2A1015});
    }

    static final ModConfigSpec SPEC;
    private static final ModConfigSpec.ConfigValue<String> CHOSEN;
    static final ModConfigSpec.IntValue RED;
    static final ModConfigSpec.IntValue GREEN;
    static final ModConfigSpec.IntValue BLUE;
    static final ModConfigSpec.IntValue DARKNESS;
    static final ModConfigSpec.IntValue PANEL;
    // not of the backdrop, but the client has one file of settings
    static final ModConfigSpec.BooleanValue HIDE_WITH_RECIPE;
    static final ModConfigSpec.BooleanValue SKIP_DISABLED;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        CHOSEN = builder.comment("dark, color, violet, ocean, forest, ember, or the name of a picture in kubejsige/backgrounds")
                // the other two were behind the panel up to version 1.4
                .define("background", DARK, value -> value instanceof String name && !name.equals("blur") && !name.equals("world"));
        RED = builder.comment("The color, when the background is \"color\"").defineInRange("red", 32, 0, 255);
        GREEN = builder.defineInRange("green", 48, 0, 255);
        BLUE = builder.defineInRange("blue", 96, 0, 255);
        DARKNESS = builder.comment("How much a picture is darkened, in percent").defineInRange("darkness", 55, 0, 100);
        PANEL = builder.comment("How much the panel covers the world behind it, in percent").defineInRange("panel", 100, 30, 100);
        HIDE_WITH_RECIPE = builder.comment("Whether disabling a recipe also hides in JEI what it makes").define("hide_with_recipe", false);
        SKIP_DISABLED = builder.comment("Whether disabled recipes are listed only among the changed ones").define("skip_disabled", true);
        SPEC = builder.build();
    }

    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(KubeJsIge.MODID, "background");
    /** The picture in the texture; its width is 0 when it could not be read. */
    private static String loaded = "";
    private static int width;
    private static int height;
    /** The color of the whole picture on average. */
    private static int average;

    static boolean isPicture() {
        String chosen = CHOSEN.get();
        return !chosen.equals(DARK) && !chosen.equals(OWN) && !COLORS.containsKey(chosen) && load(chosen);
    }

    /** The upper and the lower color of what is not a picture. */
    private static int[] colors() {
        String chosen = CHOSEN.get();
        return chosen.equals(OWN) ? new int[] {color(), color()} : COLORS.getOrDefault(chosen, DARK_COLOR);
    }

    static int color() {
        return FastColor.ARGB32.color(RED.get(), GREEN.get(), BLUE.get());
    }

    static void color(int color) {
        RED.set(FastColor.ARGB32.red(color));
        GREEN.set(FastColor.ARGB32.green(color));
        BLUE.set(FastColor.ARGB32.blue(color));
        own();
    }

    static void own() {
        CHOSEN.set(OWN);
        paint();
    }

    /** Fits the colors of the widgets to the panel. */
    static void paint() {
        boolean picture = isPicture();
        int[] colors = colors();
        int panel = picture ? Ui.mix(average, 0xFF000000, DARKNESS.get() / 100.0F) : Ui.mix(colors[0], colors[1], 0.5F);
        Ui.paint(Ui.mix(WORLD, panel, PANEL.get() / 100.0F), picture ? 0.7F : colors[0] != colors[1] ? 0.6F : 1.0F);
    }

    static void draw(GuiGraphics g, int x, int y, int w, int h) {
        float cover = PANEL.get() / 100.0F;
        if (cover == 1.0F) { // it would be seen through the panel
            Ui.shadow(g, x, y, w, h);
        }
        if (isPicture()) {
            picture(g, x, y, w, h, cover);
        } else {
            int[] colors = colors();
            Ui.round(g, x, y, w, h, 7, Ui.alpha(colors[0], cover), Ui.alpha(colors[1], cover));
        }
        Ui.ring(g, x, y, w, h, 7, Ui.LINE);
    }

    /** The middle of the picture, as much as fits, with round corners. */
    private static void picture(GuiGraphics g, int x, int y, int w, int h, float cover) {
        float scale = Math.min((float) width / w, (float) height / h);
        float light = 1.0F - DARKNESS.get() / 100.0F;
        float middleX = x + w / 2.0F;
        float middleY = y + h / 2.0F;
        g.flush();
        RenderSystem.setShaderTexture(0, TEXTURE);
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.enableBlend();
        Matrix4f pose = g.pose().last().pose();
        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLE_FAN, DefaultVertexFormat.POSITION_TEX_COLOR);
        buffer.addVertex(pose, middleX, middleY, 0.0F).setUv(0.5F, 0.5F).setColor(light, light, light, cover);
        int steps = 8;
        for (int i = 0; i <= 4 * (steps + 1); i++) { // around the four corners and back to the first
            int corner = i / (steps + 1) % 4;
            double angle = (corner + i % (steps + 1) / (double) steps) * Math.PI / 2.0;
            float atX = (corner == 0 || corner == 3 ? x + w - 7 : x + 7) + 7 * (float) Math.cos(angle);
            float atY = (corner < 2 ? y + 7 : y + h - 7) - 7 * (float) Math.sin(angle);
            buffer.addVertex(pose, atX, atY, 0.0F)
                    .setUv(0.5F + (atX - middleX) * scale / width, 0.5F + (atY - middleY) * scale / height)
                    .setColor(light, light, light, cover);
        }
        BufferUploader.drawWithShader(buffer.buildOrThrow());
        RenderSystem.disableBlend();
    }

    // shortcut: read while the game waits, some tenths of a second for a 4K picture; move to a thread if that is felt
    private static boolean load(String name) {
        if (!name.equals(loaded)) {
            loaded = name;
            width = 0;
            try {
                BufferedImage picture = ImageIO.read(PICTURES.resolve(name).toFile());
                if (picture == null || Math.max(picture.getWidth(), picture.getHeight()) > RenderSystem.maxSupportedTextureSize()) {
                    throw new IOException("not a picture, or too big");
                }
                NativeImage pixels = new NativeImage(picture.getWidth(), picture.getHeight(), false);
                long red = 0;
                long green = 0;
                long blue = 0;
                for (int y = 0; y < picture.getHeight(); y++) {
                    for (int x = 0; x < picture.getWidth(); x++) {
                        int color = picture.getRGB(x, y) | 0xFF000000;
                        pixels.setPixelRGBA(x, y, FastColor.ABGR32.fromArgb32(color));
                        red += FastColor.ARGB32.red(color);
                        green += FastColor.ARGB32.green(color);
                        blue += FastColor.ARGB32.blue(color);
                    }
                }
                long all = (long) picture.getWidth() * picture.getHeight();
                average = FastColor.ARGB32.color((int) (red / all), (int) (green / all), (int) (blue / all));
                DynamicTexture texture = new DynamicTexture(pixels);
                texture.setFilter(true, false);
                Minecraft.getInstance().getTextureManager().register(TEXTURE, texture);
                width = picture.getWidth();
                height = picture.getHeight();
            } catch (IOException | RuntimeException e) {
                KubeJsIge.LOGGER.warn("The background {} cannot be read: {}", name, e.toString());
            }
        }
        return width > 0;
    }

    /** The names of the pictures the player put into the folder. */
    static List<String> pictures() {
        if (!Files.isDirectory(PICTURES)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(PICTURES)) {
            return files.map(file -> file.getFileName().toString()).filter(name -> name.matches("(?i).+\\.(png|jpe?g|bmp|gif)")).sorted().toList();
        } catch (IOException e) {
            KubeJsIge.LOGGER.warn("The folder of backgrounds cannot be read: {}", e.toString());
            return List.of();
        }
    }

    static List<Choice> choices() {
        List<Choice> choices = new ArrayList<>();
        choices.add(choice(DARK, (g, x, y) -> Ui.box(g, x, y, 16, 16, 4, DARK_COLOR[0], Ui.MUTED)));
        choices.add(choice(OWN, (g, x, y) -> Ui.box(g, x, y, 16, 16, 4, color(), Ui.MUTED)));
        COLORS.forEach((name, colors) -> choices.add(choice(name, (g, x, y) -> Ui.round(g, x, y, 16, 16, 4, colors[0], colors[1]))));
        for (String name : pictures()) {
            choices.add(new Choice(Component.literal(name), null, (g, x, y) -> Ui.icon(g, Icon.PICTURE, x + 2, y + 2, 12, Ui.TEXT),
                    () -> CHOSEN.get().equals(name), () -> {
                        loaded = ""; // the file may have changed
                        if (load(name)) {
                            CHOSEN.set(name);
                        } else if (Minecraft.getInstance().screen instanceof EditorScreen screen) {
                            screen.fail(Component.translatable("kubejsige.bad_picture", name));
                        }
                        paint();
                    }));
        }
        return choices;
    }

    private static Choice choice(String name, ChoiceModal.Picture picture) {
        return new Choice(Component.translatable("kubejsige.background." + name), null, picture, () -> CHOSEN.get().equals(name), () -> {
            CHOSEN.set(name);
            paint();
        });
    }

    private Backdrop() {}
}
