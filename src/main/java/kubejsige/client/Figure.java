package kubejsige.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.mojang.serialization.JsonOps;
import kubejsige.KubeJsIge;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/** The mob of a data model as Hostile Neural Networks draws it in a slot, with what is over the edges of the slot. */
final class Figure extends AbstractWidget {
    static final int SIZE = 62;
    private static final int SLOT = 32;
    private static final Component TITLE = Component.translatable("kubejsige.figure");
    // how the mod places the mob: its size in a slot, where its feet are, and how far it is turned
    private static final float UNIT = 0.4F;
    private static final float FLOOR = 0.32F;
    private static final float TURN = -30.0F;
    private static final float MOST_OFFSET = 5.0F;

    private final JsonObject recipe;
    @Nullable private Entity mob;
    /** What the mob was made of. */
    private String made = "";

    Figure(JsonObject recipe) {
        super(0, 0, SIZE, SIZE, TITLE);
        this.recipe = recipe;
        this.active = false;
    }

    /** A number of the display. */
    static float number(JsonObject recipe, String key) {
        return display(recipe).get(key) instanceof JsonPrimitive number && number.isNumber() ? number.getAsFloat() : usual(key);
    }

    /** Leaves out what the mod has anyway. */
    static void number(JsonObject recipe, String key, double value) {
        double now = Math.round(value * 100.0) / 100.0;
        if (now == usual(key)) {
            display(recipe).remove(key);
        } else {
            display(recipe).addProperty(key, now);
        }
    }

    private static float usual(String key) {
        return key.equals("scale") ? 1.0F : 0.0F;
    }

    private static JsonObject display(JsonObject recipe) {
        return recipe.get("display") instanceof JsonObject display ? display : new JsonObject();
    }

    /** Puts the whole mob into the slot, or does nothing when it cannot be drawn. */
    static void fit(JsonObject recipe) {
        Entity mob = mob(recipe);
        Bounds all = new Bounds();
        PoseStack pose = new PoseStack();
        pose.mulPose(Axis.YP.rotationDegrees(TURN));
        if (mob == null || !draw(mob, pose, type -> all, 0.0F, 0.0F, 0.0F)) {
            return;
        }
        if (all.low.x > all.high.x) { // it is drawn past the buffers
            all.addVertex(-mob.getBbWidth() / 2.0F, 0.0F, -mob.getBbWidth() / 2.0F).addVertex(mob.getBbWidth() / 2.0F, mob.getBbHeight(), mob.getBbWidth() / 2.0F);
        }
        Vector3f size = all.high.sub(all.low, new Vector3f());
        float wide = Math.max(size.x, size.z); // in the hand it is seen from all sides
        number(recipe, "scale", Mth.clamp(Math.min(1.0F / wide, (0.5F + FLOOR) / size.y) / UNIT, 0.01F, 2.0F));
        Vector3f middle = all.low.add(all.high, new Vector3f()).mul(-0.5F);
        Vector3f move = new Vector3f(middle.x, 0.0F, middle.z).rotateY((float) Math.toRadians(-TURN));
        offset(recipe, "x_offset", move.x, wide);
        offset(recipe, "y_offset", -all.low.y, size.y);
        offset(recipe, "z_offset", move.z, wide);
    }

    private static void offset(JsonObject recipe, String key, float value, float size) {
        number(recipe, key, Math.abs(value) < size / 5.0F ? 0.0 : Mth.clamp(value, -MOST_OFFSET, MOST_OFFSET));
    }

    @Nullable
    private static Entity mob(JsonObject recipe) {
        ResourceLocation id = recipe.get("entity") instanceof JsonPrimitive name ? ResourceLocation.tryParse(name.getAsString()) : null;
        try {
            Entity mob = id == null ? null : BuiltInRegistries.ENTITY_TYPE.getOptional(id).map(type -> type.create(Minecraft.getInstance().level)).orElse(null);
            JsonElement nbt = display(recipe).get("nbt");
            if (mob != null && nbt != null) {
                Tag tag = nbt.isJsonPrimitive() ? TagParser.parseTag(nbt.getAsString()) : JsonOps.INSTANCE.convertTo(NbtOps.INSTANCE, nbt);
                mob.load((CompoundTag) tag);
            }
            return mob;
        } catch (Exception e) { // a mob of another mod, or the nbt is not finished
            KubeJsIge.LOGGER.warn("{} cannot be shown", id, e);
            return null;
        }
    }

    /** @return false when its mod cannot draw it */
    private static boolean draw(Entity mob, PoseStack pose, MultiBufferSource buffers, float x, float y, float z) {
        mob.setYRot(0.0F);
        if (mob instanceof LivingEntity living) {
            living.yBodyRot = 0.0F;
            living.yHeadRot = 0.0F;
            living.yHeadRotO = 0.0F;
        }
        EntityRenderDispatcher renderers = Minecraft.getInstance().getEntityRenderDispatcher();
        renderers.setRenderShadow(false);
        try {
            renderers.render(mob, x, y, z, 0.0F, 1.0F, pose, buffers, LightTexture.FULL_BRIGHT);
            return true;
        } catch (RuntimeException e) {
            KubeJsIge.LOGGER.warn("{} cannot be drawn", mob.getType(), e);
            return false;
        } finally {
            renderers.setRenderShadow(true);
        }
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partial) {
        int x = this.getX();
        int y = this.getY();
        int edge = (SIZE - SLOT) / 2;
        Ui.box(g, x, y, SIZE, SIZE, 5, Ui.CARD, Ui.LINE);
        Ui.box(g, x + edge - 1, y + edge - 1, SLOT + 2, SLOT + 2, 3, Ui.RAISED, Ui.ACCENT);
        String of = this.recipe.get("entity") + "" + display(this.recipe).get("nbt");
        if (!of.equals(this.made)) {
            this.made = of;
            this.mob = mob(this.recipe);
        }
        if (this.mob == null) {
            return;
        }
        this.mob.tickCount = Minecraft.getInstance().player.tickCount;
        float scale = number(this.recipe, "scale") * UNIT;
        PoseStack pose = new PoseStack(); // stays apart when the drawing fails in the middle
        pose.last().pose().set(g.pose().last().pose()).translate(x + SIZE / 2.0F, y + SIZE / 2.0F, 50.0F).scale(1.0F, 1.0F, 0.1F); // flat, so that nothing above is cut
        pose.scale(SLOT, -SLOT, SLOT);
        pose.translate(0.0F, -FLOOR, 0.0F);
        pose.scale(scale, scale, scale);
        pose.mulPose(Axis.YP.rotationDegrees(TURN));
        g.enableScissor(x + 1, y + 1, x + SIZE - 1, y + SIZE - 1);
        g.flush();
        Lighting.setupForEntityInInventory();
        if (!draw(this.mob, pose, g.bufferSource(), number(this.recipe, "x_offset"), number(this.recipe, "y_offset"), number(this.recipe, "z_offset"))) {
            this.mob = null;
        }
        g.flush();
        Lighting.setupFor3DItems();
        g.disableScissor();
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, TITLE);
    }

    /** Takes what would be drawn and remembers only how far it goes. */
    private static final class Bounds implements VertexConsumer {
        final Vector3f low = new Vector3f(Float.POSITIVE_INFINITY);
        final Vector3f high = new Vector3f(Float.NEGATIVE_INFINITY);

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            Vector3f at = new Vector3f(x, y, z);
            if (at.isFinite()) {
                this.low.min(at);
                this.high.max(at);
            }
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            return this;
        }
    }
}
