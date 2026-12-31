package kubejsige.client;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.List;
import java.util.function.Supplier;
import kubejsige.client.Ui.Icon;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.RenderShape;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.jetbrains.annotations.Nullable;

/** A structure in space. It turns by itself until somebody turns it, and a click shows it large. */
final class Preview extends AbstractWidget {
    private static final Component TITLE = Component.translatable("kubejsige.preview");
    // the same view in the small one and the large one, also after a change of the recipe
    private static float turn = 30.0F;
    private static float tilt = 25.0F;
    private static boolean turned;
    private static long last;

    /** Light enough for the dark stone most altars are made of. */
    private static final int BACK = 0xFF474259;

    private final Supplier<Build> build;
    private final boolean large;
    private float zoom = 1.0F;
    private boolean dragged;

    Preview(Supplier<@Nullable Build> build, int width, int height, boolean large) {
        super(0, 0, width, height, TITLE);
        this.build = build;
        this.large = large;
    }

    @Override
    public void onClick(double mouseX, double mouseY) {
        this.dragged = false;
    }

    @Override
    protected void onDrag(double mouseX, double mouseY, double byX, double byY) {
        this.dragged = true;
        turned = true;
        turn += (float) byX;
        tilt = Mth.clamp(tilt + (float) byY, -90.0F, 90.0F);
    }

    @Override
    public void onRelease(double mouseX, double mouseY) {
        if (!this.dragged && !this.large) {
            new Large(this.build).open();
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double sideways, double turned) {
        if (!this.large) {
            return false;
        }
        this.zoom = Mth.clamp(this.zoom * (float) Math.pow(1.15, turned), 0.5F, 6.0F);
        return true;
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partial) {
        int x = this.getX();
        int y = this.getY();
        Ui.box(g, x, y, this.width, this.height, 5, Ui.tone(BACK), this.isHovered() && !this.large ? Ui.ACCENT : Ui.LINE);
        long now = Util.getMillis();
        if (!turned) {
            turn += Math.min(now - last, 100L) * 0.02F;
        }
        last = now;
        Build shown = this.build.get();
        if (shown != null) {
            g.enableScissor(x + 1, y + 1, x + this.width - 1, y + this.height - 1);
            this.draw(g, shown);
            g.disableScissor();
        }
        if (this.isHovered() && !this.large) {
            Ui.icon(g, Icon.SEARCH, x + this.width - 15, y + 5, 10, Ui.TEXT);
            Ui.tooltip(List.of(TITLE, Component.translatable("kubejsige.preview_help").withColor(Ui.MUTED)));
        }
    }

    private void draw(GuiGraphics g, Build shown) {
        double round = 0.0;
        int low = 0;
        int high = 0;
        for (Build.Part part : shown.parts()) {
            round = Math.max(round, Math.hypot(part.pos().getX(), part.pos().getZ()) + 0.7);
            low = Math.min(low, part.pos().getY());
            high = Math.max(high, part.pos().getY());
        }
        double angle = Math.toRadians(Math.abs(tilt));
        double tall = (high - low + 1) / 2.0 * Math.cos(angle) + round * Math.sin(angle);
        float scale = (float) Math.min((this.width / 2.0 - 5.0) / round, (this.height / 2.0 - 5.0) / tall) * this.zoom;

        g.flush();
        PoseStack pose = g.pose();
        pose.pushPose();
        pose.translate(this.getX() + this.width / 2.0F, this.getY() + this.height / 2.0F, 100.0F);
        pose.last().pose().scale(1.0F, 1.0F, 50.0F / (scale * (float) (round + high - low + 2))); // so deep that nothing above the screen is cut
        pose.scale(scale, -scale, scale);
        pose.mulPose(Axis.XP.rotationDegrees(tilt));
        pose.mulPose(Axis.YP.rotationDegrees(turn));
        pose.translate(0.0F, -(low + high) / 2.0F, 0.0F);
        Lighting.setupFor3DItems();
        for (Build.Part part : shown.parts()) {
            pose.pushPose();
            pose.translate(part.pos().getX(), part.pos().getY(), part.pos().getZ());
            block(g, part);
            pose.popPose();
        }
        for (Build.Held held : shown.items()) {
            if (held.stacks().isEmpty()) {
                continue;
            }
            pose.pushPose();
            pose.translate(held.pos().x, held.pos().y, held.pos().z);
            pose.mulPose(held.up().getRotation());
            pose.mulPose(Axis.YP.rotationDegrees(Util.getMillis() / 20L % 360L));
            pose.scale(held.size(), held.size(), held.size());
            ItemStack stack = held.stacks().get((int) (Util.getMillis() / 1000L % held.stacks().size()));
            Minecraft.getInstance().getItemRenderer().renderStatic(stack, held.as(), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, pose,
                    g.bufferSource(), null, 0);
            pose.popPose();
        }
        g.flush();
        pose.popPose();
    }

    /** With its middle at the origin. */
    private static void block(GuiGraphics g, Build.Part part) {
        Minecraft mc = Minecraft.getInstance();
        if (part.state().getRenderShape() == RenderShape.INVISIBLE) { // drawn by its block entity, so its item has to stand for it
            mc.getItemRenderer().renderStatic(new ItemStack(part.state().getBlock()), ItemDisplayContext.NONE,
                    LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, g.pose(), g.bufferSource(), null, 0);
            return;
        }
        g.pose().translate(-0.5F, -0.5F, -0.5F);
        mc.getBlockRenderer().renderSingleBlock(part.state(), g.pose(), g.bufferSource(), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
                ModelData.EMPTY, null);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, TITLE);
    }

    private static final class Large extends Modal {
        private final Supplier<Build> build;

        Large(Supplier<Build> build) {
            super(TITLE);
            this.build = build;
        }

        @Override
        protected void init() {
            this.middle(460, 340);
            this.addRenderableWidget(new Preview(this.build, this.panelWidth - 16, this.panelHeight - HEAD - 22, true))
                    .setPosition(this.left + 8, this.top + HEAD);
        }

        @Override
        protected void drawOver(GuiGraphics g, int mouseX, int mouseY, float partial) {
            Ui.centered(g, Component.translatable("kubejsige.preview_large"), this.left + this.panelWidth / 2, this.top + this.panelHeight - 15,
                    this.panelWidth - 20, Ui.MUTED);
        }
    }
}
