package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.genichimaruo.singulo.android.StandbyDockBlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 待機ドックの光（0.26.0）。控えめに、台そのものがゆっくり呼吸するように光る。
 * <ul>
 * <li>上板の光の輪（絵の輪と同じ半径）と、四方の側面の光の帯が、6秒ほどの周期でゆるく明るくなったり暗くなったりする。
 *     側面の帯は少しずつ遅れて明るくなるので、光が台のまわりをゆっくり巡って見える</li>
 * <li>アンドロイドが紐づくと少し明るく、立っているあいだはさらに明るくなって、足もとから淡い光の幕がゆっくり上る</li>
 * </ul>
 * 光は {@link GlowDepth#of}（シェーダーパックを使っているときはふつうの半透明の光る面）で描く。
 */
public class StandbyDockRenderer implements BlockEntityRenderer<StandbyDockBlockEntity> {
    private static final int LIGHT = 0xA8E8FF, CORE = 0xE4F8FF;
    /** 呼吸の周期（tick）。 */
    private static final float PERIOD = 120F;
    /** 上板の輪（tex_dock_top の輪 5.2〜6.6 画素）と、側面の帯（tex_dock_side の行12 = 高さ 3〜4 画素、幅 2〜13 画素）。 */
    private static final float RING_IN = 5.2F / 16, RING_OUT = 6.6F / 16;
    private static final float BAND_Y = 3.5F / 16, BAND_HALF = 6F / 16, BODY_HALF = 7F / 16;

    public StandbyDockRenderer(BlockEntityRendererProvider.Context context) {}

    /** 0〜1 のゆるい呼吸（明るいところで少し長くとどまる）。 */
    static float breath(float time, float phase) {
        float s = 0.5F + 0.5F * Mth.sin((time / PERIOD + phase) * Mth.TWO_PI);
        return s * s * (3 - 2 * s);
    }

    @Override
    public void render(StandbyDockBlockEntity be, float pt, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (be.getLevel() == null) return;
        float time = be.getLevel().getGameTime() + pt;
        VertexConsumer vc = GlowDepth.of(buffers, FxDraw.WHITE);
        boolean linked = be.linked() != null, on = linked && be.occupied();
        float strength = on ? 1F : linked ? 0.55F : 0.3F;
        float top = (float) StandbyDockBlockEntity.TOP + 0.002F;
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);

        // 上板の輪: 絵の輪の上にかさなる光と、外へにじむ淡い縁
        float b = breath(time, 0);
        pose.pushPose();
        pose.translate(0, top, 0);
        int ring = (int) (strength * (40 + 120 * b));
        FxDraw.ring(pose.last(), vc, RING_IN, RING_OUT, LIGHT, ring, ring);
        FxDraw.ring(pose.last(), vc, RING_OUT, RING_OUT + 0.05F, LIGHT, (int) (ring * 0.45F), 0);
        FxDraw.ring(pose.last(), vc, RING_IN - 0.04F, RING_IN, LIGHT, 0, (int) (ring * 0.45F));
        pose.popPose();

        // 側面の帯: 四方を少しずつ遅らせて、光が台のまわりを巡る
        for (int side = 0; side < 4; side++) {
            float s = breath(time, -side * 0.12F);
            int a = (int) (strength * (30 + 120 * s));
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(90 * side));
            band(pose.last(), vc, a);
            pose.popPose();
        }

        if (on) {
            // 足もとから上る光の幕（4本の細い光と、上ってゆく輪）
            pose.pushPose();
            pose.translate(0, top, 0);
            for (int i = 0; i < 4; i++) {
                float ang = Mth.HALF_PI * i + Mth.PI / 4;
                float x = Mth.cos(ang) * 0.4F, z = Mth.sin(ang) * 0.4F;
                FxDraw.beam(pose.last(), vc, new Vec3(x, 0, z), new Vec3(x, 1.9, z), 0.012F, LIGHT, (int) (30 + 25 * b));
            }
            for (int k = 0; k < 2; k++) {
                float rise = (time * 0.012F + k * 0.5F) % 1F;
                pose.pushPose();
                pose.translate(0, rise * 1.9F, 0);
                FxDraw.ring(pose.last(), vc, RING_IN + 0.03F, RING_OUT, CORE, (int) (80 * (1 - rise) * Math.min(1, rise * 6)), 0);
                pose.popPose();
            }
            pose.popPose();
        }
        pose.popPose();
    }

    /** 北の側面の光の帯（細い芯と、上下へ薄くなるにじみ）。面より少し外に浮かせる。 */
    private static void band(PoseStack.Pose last, VertexConsumer vc, int alpha) {
        float z = -BODY_HALF - 0.002F, x0 = -BAND_HALF, x1 = BAND_HALF;
        float core = 0.5F / 16, glow = 1.6F / 16;
        quad(last, vc, x0, x1, BAND_Y - core, BAND_Y + core, z, CORE, alpha, alpha);
        quad(last, vc, x0, x1, BAND_Y + core, BAND_Y + glow, z, LIGHT, alpha / 2, 0);
        quad(last, vc, x0, x1, BAND_Y - glow, BAND_Y - core, z, LIGHT, 0, alpha / 2);
    }

    /** 北向きの面（z 一定）の四角。下 y0 の透明度 a0 から、上 y1 の a1 へ。 */
    private static void quad(PoseStack.Pose last, VertexConsumer vc, float x0, float x1, float y0, float y1, float z,
                             int rgb, int a0, int a1) {
        FxDraw.vertex(vc, last, x0, y0, z, rgb, a0, FxDraw.FULL_BRIGHT, 0, 0, -1);
        FxDraw.vertex(vc, last, x0, y1, z, rgb, a1, FxDraw.FULL_BRIGHT, 0, 0, -1);
        FxDraw.vertex(vc, last, x1, y1, z, rgb, a1, FxDraw.FULL_BRIGHT, 0, 0, -1);
        FxDraw.vertex(vc, last, x1, y0, z, rgb, a0, FxDraw.FULL_BRIGHT, 0, 0, -1);
    }

    @Override
    public int getViewDistance() {
        return 48;
    }

    @Override
    public AABB getRenderBoundingBox(StandbyDockBlockEntity be) {
        return new AABB(be.getBlockPos()).expandTowards(0, 2, 0);
    }
}
