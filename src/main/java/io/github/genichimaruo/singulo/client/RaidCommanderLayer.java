package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.util.Mth;

/**
 * 防衛戦の指揮官の目印（0.25.0）: 背中の後ろに立って浮かぶ、魔法陣のような光の陣。名前の札の代わりに、遠くからでも指揮官とわかる。
 * <ul>
 *   <li>二重の外輪と、その内側をゆっくり回る刻みの輪（16 の刻み）</li>
 *   <li>逆に回る六芒星（2つの三角）と、内輪・中心の光</li>
 *   <li>全体がゆっくり脈打つ。陣の面は背中と平行で、体といっしょに向きを変える</li>
 * </ul>
 */
final class RaidCommanderLayer extends RenderLayer<RuinAndroid, AndroidModel> {
    static final int CRIMSON = 0xFF4A6A, PALE = 0xFFD0DA;
    /** 陣の半径（ブロック）と、背中からの距離・高さ（模型の 1/16 単位。torso の原点から）。 */
    static final float RADIUS = 0.62F, BACK = 5.0F, UP = -6.0F;

    RaidCommanderLayer(RenderLayerParent<RuinAndroid, AndroidModel> parent) {
        super(parent);
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, RuinAndroid android, float limbSwing, float limbSwingAmount,
                       float partialTick, float age, float netHeadYaw, float headPitch) {
        if (!android.raidCommander() || android.isInvisible() || !android.printed()) {
            return;
        }
        float pulse = 0.8F + 0.2F * Mth.sin(age * 0.12F);
        int a = (int) (200 * pulse);
        VertexConsumer vc = FxDraw.glow(buffers);
        pose.pushPose();
        getParentModel().toTorso(pose);
        pose.translate(0, UP / 16, BACK / 16);
        float k = 1 / AndroidRenderer.SCALE;
        pose.scale(k, k, k);
        pose.mulPose(Axis.XP.rotationDegrees(90));         // 輪（XZ 平面）を背中と平行に立てる
        float r = RADIUS;
        // 外の二重の輪
        FxDraw.ring(pose.last(), vc, r - 0.035F, r, CRIMSON, a, a);
        FxDraw.ring(pose.last(), vc, r - 0.10F, r - 0.085F, PALE, a / 2, a / 2);
        // 刻みの輪（ゆっくり回る）
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(age * 0.8F));
        for (int i = 0; i < 16; i++) {
            float ang = i * Mth.TWO_PI / 16;
            float len = i % 4 == 0 ? 0.09F : 0.05F;
            line(pose, vc, r - 0.11F, ang, r - 0.11F - len, ang, 0.018F, i % 4 == 0 ? PALE : CRIMSON, a);
        }
        pose.popPose();
        // 六芒星（逆に回る）
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-age * 1.3F));
        float s = r - 0.2F;
        for (int t = 0; t < 2; t++) {
            for (int i = 0; i < 3; i++) {
                float a0 = (t * 60 + i * 120) * Mth.DEG_TO_RAD, a1 = (t * 60 + (i + 1) * 120) * Mth.DEG_TO_RAD;
                line(pose, vc, s, a0, s, a1, 0.022F, CRIMSON, a);
            }
        }
        pose.popPose();
        // 内輪と中心の光
        FxDraw.ring(pose.last(), vc, 0.17F, 0.20F, PALE, a, a);
        FxDraw.ring(pose.last(), vc, 0, 0.09F, 0xFFFFFF, (int) (220 * pulse), 0);
        pose.popPose();
    }

    /** 陣の面（XZ 平面）の、極座標 (r0, a0) から (r1, a1) への光の線（幅 w、両面）。 */
    private static void line(PoseStack pose, VertexConsumer vc, float r0, float a0, float r1, float a1, float w, int rgb, int alpha) {
        float x0 = Mth.cos(a0) * r0, z0 = Mth.sin(a0) * r0, x1 = Mth.cos(a1) * r1, z1 = Mth.sin(a1) * r1;
        float dx = x1 - x0, dz = z1 - z0;
        float len = Mth.sqrt(dx * dx + dz * dz);
        if (len < 1e-5F) {
            return;
        }
        float px = -dz / len * w / 2, pz = dx / len * w / 2;   // 線に直交する向き
        PoseStack.Pose last = pose.last();
        int lit = FxDraw.FULL_BRIGHT;
        FxDraw.vertex(vc, last, x0 - px, 0, z0 - pz, rgb, alpha, lit, 0, 1, 0);
        FxDraw.vertex(vc, last, x0 + px, 0, z0 + pz, rgb, alpha, lit, 0, 1, 0);
        FxDraw.vertex(vc, last, x1 + px, 0, z1 + pz, rgb, alpha, lit, 0, 1, 0);
        FxDraw.vertex(vc, last, x1 - px, 0, z1 - pz, rgb, alpha, lit, 0, 1, 0);
        FxDraw.vertex(vc, last, x1 - px, 0, z1 - pz, rgb, alpha, lit, 0, -1, 0);
        FxDraw.vertex(vc, last, x1 + px, 0, z1 + pz, rgb, alpha, lit, 0, -1, 0);
        FxDraw.vertex(vc, last, x0 + px, 0, z0 + pz, rgb, alpha, lit, 0, -1, 0);
        FxDraw.vertex(vc, last, x0 - px, 0, z0 - pz, rgb, alpha, lit, 0, -1, 0);
    }
}
