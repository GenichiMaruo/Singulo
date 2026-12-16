package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.genichimaruo.singulo.android.SaberAndroid;
import io.github.genichimaruo.singulo.android.WhipAndroid;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.world.entity.Entity;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Original Saber and Whip in-world layers. Unbound until the registry gates pass. */
public final class RuinVariantRenderer<T extends RuinAndroid> extends MobRenderer<T, BladeModel<T>> {
    private static final float SCALE = 0.85F;
    private final ResourceLocation texture;
    private final ResourceLocation eyes;

    public static RuinVariantRenderer<SaberAndroid> saber(EntityRendererProvider.Context context) {
        return new RuinVariantRenderer<>(context, BladeModel.SABER_LAYER, "saber");
    }

    public static RuinVariantRenderer<WhipAndroid> whip(EntityRendererProvider.Context context) {
        return new RuinVariantRenderer<>(context, BladeModel.WHIP_LAYER, "whip");
    }

    private RuinVariantRenderer(EntityRendererProvider.Context context, ModelLayerLocation layer, String variant) {
        super(context, new BladeModel<>(context.bakeLayer(layer)), 0.35F);
        texture = SinguloFabric.id("textures/entity/" + variant + "_android.png");
        eyes = SinguloFabric.id("textures/entity/" + variant + "_android_glow.png");
        addLayer(new Eyes());
        addLayer(new Weapons());
    }

    private static boolean charging(int state) {
        return state == RuinAndroid.STATE_CHARGING || state == RuinAndroid.STATE_SOLAR || state == RuinAndroid.STATE_RESTING
                || state == RuinAndroid.STATE_FLOAT_REST || state == RuinAndroid.STATE_SEABED_REST;
    }

    @Override public ResourceLocation getTextureLocation(T android) { return texture; }
    @Override protected void scale(T android, PoseStack pose, float partialTick) {
        pose.scale(SCALE, SCALE, SCALE);
    }

    @Override
    public void render(T android, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        float print = android.printProgress(partialTick);
        if (print < 1) {
            float plane = pose.last().pose().m31() + print * (android.getBbHeight() + 0.1F);
            super.render(android, yaw, partialTick, pose, ClipBuffers.below(buffers, plane), light);
            renderHologram(android, partialTick, pose, buffers, plane);
            renderPrintHead(android, print, partialTick, pose, buffers);
            return;
        }
        super.render(android, yaw, partialTick, pose, buffers, light);
        if (android instanceof SaberAndroid) renderSaberMoves(android, partialTick, pose, buffers);
    }

    private static VertexConsumer glow(MultiBufferSource buffers, ResourceLocation texture) {
        return buffers.getBuffer(RenderType.entityTranslucentEmissive(texture));
    }

    private void modelSpace(RuinAndroid android, float partialTick, PoseStack pose) {
        float bodyYaw = Mth.rotLerp(partialTick, android.yBodyRotO, android.yBodyRot);
        pose.mulPose(Axis.YP.rotationDegrees(180 - bodyYaw));
        pose.scale(-1, -1, 1);
        pose.scale(SCALE, SCALE, SCALE);
        pose.translate(0, -1.501F, 0);
    }

    private static void bodySpace(RuinAndroid android, float partialTick, PoseStack pose) {
        float bodyYaw = Mth.rotLerp(partialTick, android.yBodyRotO, android.yBodyRot);
        pose.mulPose(Axis.YP.rotationDegrees(180 - bodyYaw));
    }

    private static int argb(int alpha, int rgb) {
        return (Mth.clamp(alpha, 0, 255) << 24) | (rgb & 0xFFFFFF);
    }

    private void renderHologram(RuinAndroid android, float partialTick, PoseStack pose, MultiBufferSource buffers, float plane) {
        pose.pushPose();
        modelSpace(android, partialTick, pose);
        VertexConsumer vc = ClipBuffers.above(glow(buffers, texture), plane);
        int flicker = 45 + (int) (20 * Mth.sin((android.tickCount + partialTick) * 0.9F));
        model.renderToBuffer(pose, vc, FxDraw.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, argb(flicker, FxDraw.lerpRgb(android.accent(), 0xFFFFFF, 0.3F)));
        pose.popPose();
    }

    private void renderPrintHead(RuinAndroid android, float print, float partialTick, PoseStack pose, MultiBufferSource buffers) {
        float t = android.tickCount + partialTick;
        float y = print * (android.getBbHeight() + 0.1F);
        VertexConsumer vc = glow(buffers, FxDraw.WHITE);
        pose.pushPose();
        bodySpace(android, partialTick, pose);
        pose.translate(0, y, 0);
        float half = 0.42F;
        FxDraw.box(pose, vc, -half, -0.01F, -half, half, 0.01F, half, FxDraw.FULL_BRIGHT, android.accent(), 70);
        float sweep = Mth.sin(t * 0.7F) * half;
        FxDraw.beam(pose.last(), vc, new Vec3(-half - 0.08, 0, sweep), new Vec3(half + 0.08, 0, sweep), 0.06F, 0xFFFFFF, 220);
        FxDraw.beam(pose.last(), vc, new Vec3(-half - 0.08, 0, sweep), new Vec3(half + 0.08, 0, sweep), 0.16F, android.accent(), 120);
        for (int i = 0; i < 4; i++) {
            float cx = (i & 1) == 0 ? -0.5F : 0.5F;
            float cz = (i & 2) == 0 ? -0.5F : 0.5F;
            FxDraw.beam(pose.last(), vc, new Vec3(cx, -y, cz), new Vec3(cx * 0.8, 0, cz * 0.8), 0.03F, android.accent(), 150);
        }
        pose.popPose();
    }

    private void slashTrail(RuinAndroid android, float partialTick, PoseStack pose, VertexConsumer glow, float t, float fast,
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
        FxDraw.crescent(pose.last(), glow, tail, head, radius, 0.6F * amount, android.accent(), (int) (180 * fade));
        FxDraw.crescent(pose.last(), glow, tail, head, radius, 0.18F * amount, 0xFFFFFF, (int) (235 * fade));
        pose.popPose();
    }

    private void renderSaberMoves(T android, float partialTick, PoseStack pose, MultiBufferSource buffers) {
        float t = android.visibleStateTicks() + partialTick;
        float age = android.tickCount + partialTick;
        double frameTime = android.tickCount + (double) partialTick;
        var camera = entityRenderDispatcher.cameraOrientation();
        var glow = glow(buffers, FxDraw.WHITE);
        int accent = android.accent();
        switch (android.state()) {
            case SaberAndroid.STATE_SWEEP -> slashTrail(android, partialTick, pose, glow, t, 2, (float) SaberAndroid.SWEEP_REACH, 1.1F);
            case SaberAndroid.STATE_RIPOSTE -> slashTrail(android, partialTick, pose, glow, t, 1.5F, 1.7F, 1F);
            case SaberAndroid.STATE_CUT -> slashTrail(android, partialTick, pose, glow, t, 3, 1.4F, 0.6F);
            case SaberAndroid.STATE_THRUST_WINDUP -> {
                // 腰だめの剣に光が集まる
                pose.pushPose();
                bodySpace(android, partialTick, pose);
                pose.translate(0.35, 0.75, -0.3);
                float k = Mth.clamp(t / SaberAndroid.THRUST_WINDUP, 0, 1);
                float pulse = 0.85F + 0.15F * (float) Math.sin(frameTime * 2.2);
                FxDraw.billboard(pose, glow, camera, (0.4F + 0.9F * k) * pulse, accent, 130);
                FxDraw.billboard(pose, glow, camera, (0.15F + 0.35F * k) * pulse, 0xFFFFFF, 230);
                pose.popPose();
            }
            case SaberAndroid.STATE_GUARD -> {
                // 正面の光の盾（六角の縁と、薄い面）
                pose.pushPose();
                bodySpace(android, partialTick, pose);
                pose.translate(0, 1.0, -0.75);
                pose.mulPose(Axis.XP.rotationDegrees(90));
                float k = Mth.clamp(t / 4, 0, 1) * (1 - Mth.clamp((t - SaberAndroid.GUARD + 4) / 4, 0, 1));
                float shimmer = 0.9F + 0.1F * Mth.sin(age * 0.2F);
                FxDraw.ring(pose.last(), glow, 0, 0.75F * k, accent, (int) (45 * shimmer), (int) (70 * shimmer));
                FxDraw.ring(pose.last(), glow, 0.7F * k, 0.8F * k, 0xFFFFFF, (int) (200 * k), (int) (120 * k));
                pose.mulPose(Axis.YP.rotationDegrees(age * 3));
                for (int i = 0; i < 6; i++) {
                    float a0 = Mth.TWO_PI * i / 6;
                    float a1 = Mth.TWO_PI * (i + 1) / 6;
                    FxDraw.beam(pose.last(), glow, new Vec3(Mth.cos(a0) * 0.55 * k, 0, Mth.sin(a0) * 0.55 * k),
                            new Vec3(Mth.cos(a1) * 0.55 * k, 0, Mth.sin(a1) * 0.55 * k), 0.04F, accent, (int) (200 * k));
                }
                pose.popPose();
            }
            case SaberAndroid.STATE_WAVE -> {
                if (t >= 6) {
                    pose.pushPose();
                    bodySpace(android, partialTick, pose);
                    pose.translate(0, 1.2, 0);
                    pose.mulPose(Axis.ZP.rotationDegrees(-60));
                    float u = Mth.clamp((t - 6) / 2, 0, 1);
                    float fade = 1 - Mth.clamp((t - 8) / 4, 0, 1);
                    FxDraw.crescent(pose.last(), glow, Mth.lerp(u, 90, -80), 90, 1.5F, 0.55F, accent, (int) (180 * fade));
                    FxDraw.crescent(pose.last(), glow, Mth.lerp(u, 90, -80), 90, 1.5F, 0.16F, 0xFFFFFF, (int) (235 * fade));
                    pose.popPose();
                }
            }
            default -> { }
        }
    }

    private final class Eyes extends RenderLayer<T, BladeModel<T>> {
        Eyes() { super(RuinVariantRenderer.this); }
        @Override
        public void render(PoseStack pose, MultiBufferSource buffers, int light, T android, float swing, float amount,
                           float partialTick, float age, float yaw, float pitch) {
            int state = android.state();
            if (state == RuinAndroid.STATE_LOW_POWER || android.jammed() || android.printProgress(partialTick) < 0.95F) return;
            int alpha = state == RuinAndroid.STATE_CHARGING || state == RuinAndroid.STATE_RESTING
                    ? (int) (70 + 60 * Mth.sin(age * 0.15F)) : 255;
            getParentModel().renderToBuffer(pose, buffers.getBuffer(RenderType.eyes(eyes)), 0xF00000,
                    OverlayTexture.NO_OVERLAY, argb(alpha, 0xFFFFFF));
        }
    }

    private final class Weapons extends RenderLayer<T, BladeModel<T>> {
        Weapons() { super(RuinVariantRenderer.this); }
        @Override public void render(PoseStack pose, MultiBufferSource buffers, int light, T android, float swing,
                                     float amount, float partialTick, float age, float yaw, float pitch) {
            if (!android.printed() || android.jammed()) return;
            if (android instanceof WhipAndroid whip) renderWhip(pose, buffers, whip, partialTick, age);
            else if (android instanceof SaberAndroid saber) renderSaber(pose, buffers, saber, partialTick, age);
        }

        private void renderWhip(PoseStack pose, MultiBufferSource buffers, WhipAndroid whip, float partialTick, float age) {
            BladeModel<T> m = getParentModel();
            Vec3 camera = entityRenderDispatcher.camera.getPosition();
            pose.pushPose();
            m.toWhip(pose);
            org.joml.Vector3f h = pose.last().pose().transformPosition(new org.joml.Vector3f());
            pose.popPose();
            Vec3 hand = new Vec3(h.x, h.y, h.z);
            Vec3 origin = whip.getPosition(partialTick).subtract(camera);
            float bodyYaw = Mth.rotLerp(partialTick, whip.yBodyRotO, whip.yBodyRot);
            Vec3 fwd = Vec3.directionFromRotation(0, bodyYaw);
            Vec3 side = new Vec3(-fwd.z, 0, fwd.x);
            Vec3 up = new Vec3(0, 1, 0);
            int state = whip.state();
            float t = (whip.visibleStateTicks() + partialTick);
            Vec3 end;
            Vec3 ctrl;
            float wave = 0;
            float tension = 0;
            switch (state) {
                case WhipAndroid.STATE_LASH_WINDUP -> {
                    float k = Mth.clamp(t / 6, 0, 1);
                    end = origin.add(up.scale(2.2 + 0.4 * k)).subtract(fwd.scale(1.2 + 0.6 * k));
                    ctrl = hand.add(up.scale(0.7)).subtract(fwd.scale(0.4));
                    wave = 0.12F;
                }
                case WhipAndroid.STATE_LASH, WhipAndroid.STATE_BIND -> {
                    Entity linked = whip.linked();
                    if (state == WhipAndroid.STATE_BIND && linked != null && t >= WhipAndroid.BIND_THROW) {
                        end = linked.getPosition(partialTick).add(0, linked.getBbHeight() * 0.55, 0).subtract(camera);
                        ctrl = hand.lerp(end, 0.5).add(0, -0.15, 0);
                        tension = 1;
                        wave = 0.05F;
                    } else {
                        if (state == WhipAndroid.STATE_BIND) {
                            Entity aim = whip.bindAim();
                            Vec3 tip = origin.add(fwd.scale(whip.bindReach())).add(up);
                            if (aim != null && whip.distanceTo(aim) <= whip.bindReach() + aim.getBbWidth() / 2) {
                                tip = aim.getPosition(partialTick).subtract(camera).add(0, aim.getBbHeight() * .55, 0);
                            }
                            double extension = Mth.smoothstep(Mth.clamp(t / WhipAndroid.BIND_THROW, 0, 1));
                            end = origin.add(fwd.scale(.6)).add(up).lerp(tip, extension);
                        } else {
                            float full = (float) whip.reach();
                            float reach = t < 2 ? Mth.lerp(t / 2, 0.6F, full)
                                    : t < 4 ? full : Mth.lerp(Mth.clamp((t - 4) / 5, 0, 1), full, 1.2F);
                            end = origin.add(fwd.scale(reach)).add(up);
                        }
                        ctrl = hand.lerp(end, 0.4).add(up.scale(0.6 * (1 - Mth.clamp(t / 3, 0, 1))));
                        wave = 0.35F * (1 - Mth.clamp(t / 8, 0, 1));
                    }
                }
                case WhipAndroid.STATE_CRACK -> {
                    float u = 1 - (1 - Mth.clamp(t / 2, 0, 1)) * (1 - Mth.clamp(t / 2, 0, 1));
                    double a = Math.toRadians(Mth.lerp(u, 70, -70));
                    Vec3 dir = fwd.scale(Math.cos(a)).add(side.scale(Math.sin(a)));
                    end = origin.add(dir.scale(2.8)).add(up.scale(0.9));
                    ctrl = hand.lerp(end, 0.5).add(side.scale(0.4 * (1 - u)));
                    wave = 0.15F;
                }
                case WhipAndroid.STATE_SLAM_WINDUP -> {
                    double a = age * 1.4;
                    end = origin.add(up.scale(2.9)).add(fwd.scale(Math.cos(a) * 1.5)).add(side.scale(Math.sin(a) * 1.5));
                    ctrl = hand.add(up.scale(0.8));
                    wave = 0.08F;
                }
                case WhipAndroid.STATE_SLAM -> {
                    float u = 1 - (1 - Mth.clamp(t / 2, 0, 1)) * (1 - Mth.clamp(t / 2, 0, 1));
                    float back = Mth.clamp((t - 9) / 5, 0, 1);
                    end = origin.add(fwd.scale(Mth.lerp(u, -0.5F, 3.3F) * (1 - back) + 0.4 * back))
                            .add(up.scale(Mth.lerp(u, 2.9F, 0.05F)));
                    ctrl = hand.lerp(end, 0.5).add(up.scale(0.5 * (1 - u)));
                    wave = 0.1F;
                    shockwave(origin, fwd, side, t, age, buffers);
                }
                default -> {
                    // 床へ垂れて、少し後ろへ引きずる
                    Vec3 ground = new Vec3(hand.x, origin.y + 0.03, hand.z).subtract(fwd.scale(0.25));
                    float sway = Mth.sin(age * 0.08F) * 0.06F;
                    end = ground.subtract(fwd.scale(0.9)).add(side.scale(0.25 + sway));
                    ctrl = new Vec3(hand.x, origin.y + 0.15, hand.z).add(side.scale(sway));
                    wave = 0.03F;
                }
            }
            // 光は足し合わせで描く（深度を書かないので、交差した板どうしが隠し合ってちらつかない）
            drawWhip(hand, ctrl, end, side, wave, tension, age, glow(buffers, FxDraw.WHITE),
                    whip.active() || charging(state) ? 1F : 0.4F);
        }

        /** 柄の先 from から end まで、二次曲線に波を足した鞭。 */
        private void drawWhip(Vec3 from, Vec3 ctrl, Vec3 end, Vec3 side, float wave, float tension, float age, VertexConsumer vc,
                              float brightness) {
            PoseStack.Pose id = new PoseStack().last();
            int n = 20;
            Vec3 prev = from;
            for (int i = 1; i <= n; i++) {
                float s = (float) i / n;
                Vec3 p = from.scale((1 - s) * (1 - s)).add(ctrl.scale(2 * (1 - s) * s)).add(end.scale(s * s));
                double w = wave * Math.sin(s * Math.PI * 3 - age * 0.9) * 4 * s * (1 - s) * (1 - tension * 0.7);
                p = p.add(side.scale(w)).add(0, w * 0.5, 0);
                float width = Mth.lerp(s, 0.075F, 0.035F);
                FxDraw.beam(id, vc, prev, p, width * 1.8F, WhipAndroid.ACCENT, (int) (150 * brightness));
                FxDraw.beam(id, vc, prev, p, width * 0.55F, 0xFFFFFF, (int) (235 * brightness));
                prev = p;
            }
        }

        /** 叩きつけの衝撃波: 床を前へ走る光の帯と、先端の光。 */
        private void shockwave(Vec3 origin, Vec3 fwd, Vec3 side, float t, float age, MultiBufferSource buffers) {
            if (t < 1) {
                return;
            }
            float front = (float) Math.min(WhipAndroid.WAVE_RANGE, 1.2 + (t - 1) * WhipAndroid.WAVE_SPEED);
            float fade = 1 - Mth.clamp((t - 10) / 4, 0, 1);
            VertexConsumer vc = glow(buffers, FxDraw.WHITE);
            PoseStack.Pose id = new PoseStack().last();
            Vec3 a = origin.add(fwd.scale(1.0)).add(0, 0.05, 0);
            Vec3 b = origin.add(fwd.scale(front)).add(0, 0.05, 0);
            FxDraw.beam(id, vc, a, b, 0.55F, WhipAndroid.ACCENT, (int) (90 * fade));
            FxDraw.beam(id, vc, a, b, 0.14F, 0xFFFFFF, (int) (200 * fade));
            // 波の先: 立ち上がる光の板
            for (int k = -2; k <= 2; k++) {
                Vec3 base = b.add(side.scale(k * 0.25));
                double h = 0.5 + 0.35 * Math.abs(Math.sin(age * 1.7 + k));
                FxDraw.beam(id, vc, base, base.add(0, h * (1 - Math.abs(k) * 0.2), 0), 0.12F, WhipAndroid.ACCENT, (int) (200 * fade));
            }
        }
        private void renderSaber(PoseStack pose, MultiBufferSource buffers, SaberAndroid android, float partialTick, float age) {
            int state = android.state();
            float t = (android.visibleStateTicks() + partialTick);
            float len = 1.15F;
            float glow = 1F;
            if (state == SaberAndroid.STATE_SWEEP) {
                float out = t < 2 ? t / 2 : t < 5 ? 1 : 1 - Mth.clamp((t - 5) / 3, 0, 1);
                len = Mth.lerp(out, 1.15F, (float) SaberAndroid.SWEEP_REACH);
            } else if (state == SaberAndroid.STATE_THRUST_WINDUP || state == SaberAndroid.STATE_GUARD) {
                glow = 1.25F + 0.1F * Mth.sin(age * 0.25F);
            } else if (state == SaberAndroid.STATE_THRUST && t < 5) {
                len = 1.5F;
                glow = 1.3F;
            } else if (state == RuinAndroid.STATE_LOW_POWER) {
                len = 0.35F;
                glow = 0.35F;
            } else if (charging(state)) {
                len = 0.6F;
                glow = 0.5F;
            }
            // 柄の座標（+Y が刀身の向き。体の大きさ SCALE で縮んでいるので、ブロックの長さは SCALE で割る）で、
            // 四角い光の棒を2重（色の外側と白い芯）に描く。細い板と違って、どの向きから見ても途切れない
            pose.pushPose();
            getParentModel().toHilt(pose);
            pose.translate(0, 3.5F / 16, 0);
            float l = len / SCALE;
            float outer = 0.045F * glow / SCALE;
            float core = 0.017F / SCALE;
            int a = (int) Math.min(255, 140 * glow);
            int c = (int) (230 * Math.min(1, glow));
            // 芯を別の描き先で先に描いてから、外側を描く（同じ描き先だと、並べ替えで芯が隠れることがある）
            FxDraw.box(pose, RuinVariantRenderer.glow(buffers, FxDraw.WHITE), -core, 0, -core, core, l + 0.08F / SCALE, core, FxDraw.FULL_BRIGHT, 0xFFFFFF, c);
            FxDraw.box(pose, RuinVariantRenderer.glow(buffers, FxDraw.WHITE), -outer, 0, -outer, outer, l, outer, FxDraw.FULL_BRIGHT, SaberAndroid.ACCENT, a);
            pose.popPose();
        }
    }
}
