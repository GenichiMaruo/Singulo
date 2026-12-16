package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.genichimaruo.singulo.android.BladeAndroid;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Blade-only slice of the original renderer; can be bound after the production variant gates pass. */
public final class BladeRenderer extends MobRenderer<BladeAndroid, BladeModel<BladeAndroid>> {
    private static final float SCALE = 0.85F;
    private static final ResourceLocation TEXTURE = SinguloFabric.id("textures/entity/blade_android.png");
    private static final ResourceLocation EYES = SinguloFabric.id("textures/entity/blade_android_glow.png");

    public BladeRenderer(EntityRendererProvider.Context context) {
        super(context, new BladeModel<>(context.bakeLayer(BladeModel.LAYER)), 0.35F);
        addLayer(new Eyes(this));
        addLayer(new Weapon(this));
    }

    @Override public ResourceLocation getTextureLocation(BladeAndroid android) { return TEXTURE; }
    @Override protected void scale(BladeAndroid android, PoseStack pose, float partialTick) {
        pose.scale(SCALE, SCALE, SCALE);
    }

    @Override
    public void render(BladeAndroid android, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        float print = android.printProgress(partialTick);
        if (print < 1) {
            float plane = pose.last().pose().m31() + print * (android.getBbHeight() + 0.1F);
            super.render(android, yaw, partialTick, pose, ClipBuffers.below(buffers, plane), light);
            renderHologram(android, partialTick, pose, buffers, plane);
            renderPrintHead(android, print, partialTick, pose, buffers);
            return;
        }
        super.render(android, yaw, partialTick, pose, buffers, light);
        renderMoves(android, partialTick, pose, buffers);
    }

    private static VertexConsumer glow(MultiBufferSource buffers, ResourceLocation texture) {
        return buffers.getBuffer(RenderType.entityTranslucentEmissive(texture));
    }

    private void renderMoves(BladeAndroid android, float partialTick, PoseStack pose, MultiBufferSource buffers) {
        float t = android.visibleStateTicks() + partialTick;
        double frameTime = android.tickCount + (double) partialTick;
        var camera = entityRenderDispatcher.cameraOrientation();
        VertexConsumer glow = glow(buffers, FxDraw.WHITE);
        int accent = BladeAndroid.ACCENT;
        switch (android.state()) {
            case BladeAndroid.STATE_DASH_WINDUP -> {
                // 刃に光が集まる
                pose.pushPose();
                bodySpace(android, partialTick, pose);
                pose.translate(0.45, 0.95, 0.35);
                float k = Mth.clamp(t / BladeAndroid.DASH_WINDUP, 0, 1);
                float pulse = 0.85F + 0.15F * (float) Math.sin(frameTime * 2);
                FxDraw.billboard(pose, glow, camera, (0.5F + 0.9F * k) * pulse, accent, 140);
                FxDraw.billboard(pose, glow, camera, (0.2F + 0.35F * k) * pulse, 0xFFFFFF, 230);
                pose.popPose();
            }
            case BladeAndroid.STATE_DASH -> renderAfterimages(android, partialTick, pose, buffers, 1F);
            case BladeAndroid.STATE_SLASH -> {
                if (t < 3) {
                    renderAfterimages(android, partialTick, pose, buffers, 1 - t / 3);
                    // 別の描画先を取り出すと、前に取り出した描画先は閉じられるので、取り直す
                    glow = glow(buffers, FxDraw.WHITE);
                }
                slashTrail(android, partialTick, pose, glow, t, 4, 1.45F, 1F);
            }
            case BladeAndroid.STATE_SWING -> slashTrail(android, partialTick, pose, glow, t, 3, 1.25F, 0.6F);
            default -> { }
        }
    }

    private void modelSpace(BladeAndroid android, float partialTick, PoseStack pose) {
        float bodyYaw = Mth.rotLerp(partialTick, android.yBodyRotO, android.yBodyRot);
        pose.mulPose(Axis.YP.rotationDegrees(180 - bodyYaw));
        pose.scale(-1, -1, 1);
        pose.scale(SCALE, SCALE, SCALE);
        pose.translate(0, -1.501F, 0);
    }

    private static void bodySpace(BladeAndroid android, float partialTick, PoseStack pose) {
        float bodyYaw = Mth.rotLerp(partialTick, android.yBodyRotO, android.yBodyRot);
        pose.mulPose(Axis.YP.rotationDegrees(180 - bodyYaw));
    }

    private static int argb(int alpha, int rgb) {
        return (Mth.clamp(alpha, 0, 255) << 24) | (rgb & 0xFFFFFF);
    }

    private void renderHologram(BladeAndroid android, float partialTick, PoseStack pose, MultiBufferSource buffers, float plane) {
        pose.pushPose();
        modelSpace(android, partialTick, pose);
        VertexConsumer vc = ClipBuffers.above(glow(buffers, TEXTURE), plane);
        int flicker = 45 + (int) (20 * Mth.sin((android.tickCount + partialTick) * 0.9F));
        model.renderToBuffer(pose, vc, FxDraw.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, argb(flicker, FxDraw.lerpRgb(BladeAndroid.ACCENT, 0xFFFFFF, 0.3F)));
        pose.popPose();
    }

    private void renderPrintHead(BladeAndroid android, float print, float partialTick, PoseStack pose, MultiBufferSource buffers) {
        float t = android.tickCount + partialTick;
        float y = print * (android.getBbHeight() + 0.1F);
        VertexConsumer vc = glow(buffers, FxDraw.WHITE);
        pose.pushPose();
        bodySpace(android, partialTick, pose);
        pose.translate(0, y, 0);
        float half = 0.42F;
        FxDraw.box(pose, vc, -half, -0.01F, -half, half, 0.01F, half, FxDraw.FULL_BRIGHT, BladeAndroid.ACCENT, 70);
        float sweep = Mth.sin(t * 0.7F) * half;
        FxDraw.beam(pose.last(), vc, new Vec3(-half - 0.08, 0, sweep), new Vec3(half + 0.08, 0, sweep), 0.06F, 0xFFFFFF, 220);
        FxDraw.beam(pose.last(), vc, new Vec3(-half - 0.08, 0, sweep), new Vec3(half + 0.08, 0, sweep), 0.16F, BladeAndroid.ACCENT, 120);
        for (int i = 0; i < 4; i++) {
            float cx = (i & 1) == 0 ? -0.5F : 0.5F;
            float cz = (i & 2) == 0 ? -0.5F : 0.5F;
            FxDraw.beam(pose.last(), vc, new Vec3(cx, -y, cz), new Vec3(cx * 0.8, 0, cz * 0.8), 0.03F, BladeAndroid.ACCENT, 150);
        }
        pose.popPose();
    }

    private void slashTrail(BladeAndroid android, float partialTick, PoseStack pose, VertexConsumer glow, float t, float fast,
                            float radius, float amount) {
        float u = 1 - (1 - Mth.clamp(t / fast, 0, 1)) * (1 - Mth.clamp(t / fast, 0, 1));
        float fade = 1 - Mth.clamp((t - fast) / 4, 0, 1);
        if (fade <= 0) {
            return;
        }
        float head = Mth.lerp(u, 120 * amount, -55 * amount);
        float tail = Math.min(120 * amount, head + 150 * amount);
        pose.pushPose();
        bodySpace(android, partialTick, pose);
        pose.translate(0, 1.0, 0);
        pose.mulPose(Axis.ZP.rotationDegrees(-14));
        FxDraw.crescent(pose.last(), glow, tail, head, radius, 0.6F * amount, BladeAndroid.ACCENT, (int) (180 * fade));
        FxDraw.crescent(pose.last(), glow, tail, head, radius, 0.18F * amount, 0xFFFFFF, (int) (235 * fade));
        pose.popPose();
    }

    private void renderAfterimages(BladeAndroid android, float partialTick, PoseStack pose, MultiBufferSource buffers, float strength) {
        Vec3 v = android.getDeltaMovement().multiply(1, 0, 1);
        Vec3 dir = v.lengthSqr() > 1e-4 ? v.normalize() : Vec3.directionFromRotation(0, android.yBodyRot);
        VertexConsumer vc = glow(buffers, TEXTURE);
        for (int i = 1; i <= 3; i++) {
            pose.pushPose();
            pose.translate(-dir.x * 0.55 * i, 0, -dir.z * 0.55 * i);
            modelSpace(android, partialTick, pose);
            int alpha = (int) (strength * (110 - 30 * i));
            model.renderToBuffer(pose, vc, FxDraw.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, argb(alpha, FxDraw.lerpRgb(BladeAndroid.ACCENT, 0xFFFFFF, 0.25F)));
            pose.popPose();
        }
    }

    private static final class Eyes extends RenderLayer<BladeAndroid, BladeModel<BladeAndroid>> {
        Eyes(RenderLayerParent<BladeAndroid, BladeModel<BladeAndroid>> parent) { super(parent); }
        @Override
        public void render(PoseStack pose, MultiBufferSource buffers, int light, BladeAndroid android, float swing, float amount,
                           float partialTick, float age, float yaw, float pitch) {
            int state = android.state();
            if (state == RuinAndroid.STATE_LOW_POWER || android.jammed() || android.printProgress(partialTick) < 0.95F) return;
            int alpha = state == RuinAndroid.STATE_CHARGING || state == RuinAndroid.STATE_RESTING
                    ? (int) (70 + 60 * Mth.sin(age * 0.15F)) : 255;
            getParentModel().renderToBuffer(pose, buffers.getBuffer(RenderType.eyes(EYES)), 0xF00000,
                    OverlayTexture.NO_OVERLAY, argb(alpha, 0xFFFFFF));
        }
    }

    private static final class Weapon extends RenderLayer<BladeAndroid, BladeModel<BladeAndroid>> {
        Weapon(RenderLayerParent<BladeAndroid, BladeModel<BladeAndroid>> parent) { super(parent); }
        @Override
        public void render(PoseStack pose, MultiBufferSource buffers, int light, BladeAndroid android, float swing, float amount,
                           float partialTick, float age, float yaw, float pitch) {
            if (!android.printed()) return;
            var model = getParentModel();
            var blade = model.blade();
            int state = android.state();
            float k = state == RuinAndroid.STATE_LOW_POWER ? 0.35F : state == BladeAndroid.STATE_DASH_WINDUP
                    || state == BladeAndroid.STATE_DASH ? 1F : 0.8F + 0.08F * Mth.sin(age * 0.3F);
            pose.pushPose();
            model.toBlade(pose);
            blade.visible = true;
            blade.render(pose, glow(buffers, TEXTURE), FxDraw.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, argb((int) (255 * k), 0xFFFFFF));
            blade.visible = false;
            blade.translateAndRotate(pose);
            float p = 1 / 16F;
            VertexConsumer fx = glow(buffers, FxDraw.WHITE);
            FxDraw.box(pose, fx, -0.9F * p, -0.4F * p, -1.4F * p, 0.9F * p, 14.9F * p, 1.4F * p,
                    FxDraw.FULL_BRIGHT, BladeAndroid.ACCENT, (int) (38 * k));
            FxDraw.box(pose, fx, -1.5F * p, -0.8F * p, -2.0F * p, 1.5F * p, 15.3F * p, 2.0F * p,
                    FxDraw.FULL_BRIGHT, BladeAndroid.ACCENT, (int) (16 * k));
            pose.popPose();
        }
    }
}
