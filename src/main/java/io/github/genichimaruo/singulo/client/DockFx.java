package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * 待機ドックで充電しているあいだの光（0.26.0）「走査の帯」。pose の原点はブロックの下の面のまん中、top は台の上の面の高さ。
 * アンドロイドは台の上に立つ（高さ 1.9 ほど）。
 * <ul>
 * <li>縁ほど明るい光の帯（短い筒）が体を上下に往復して走査し、動く向きの後ろに残光が2つ尾を引く</li>
 * <li>台の上に六角の網の目が並んでそれぞれ瞬き、体のまわりを細い光の筋が立ち上る</li>
 * </ul>
 * 光は加算の光（{@link JetForgeRenderTypes#GLOW}。並べ替えも深度もいらないので、重なってもちらつかない）。
 */
final class DockFx {
    private static final int LIGHT = 0xA8E8FF, CORE = 0xE4F8FF;
    private static final float BODY = 1.9F;

    private DockFx() {}

    static void render(PoseStack pose, MultiBufferSource buffers, float top, double time, long seed) {
        scan(pose, GlowDepth.additive(buffers).getBuffer(JetForgeRenderTypes.GLOW), top, time, seed);
    }

    private static void scan(PoseStack pose, VertexConsumer vc, float top, double time, long seed) {
        float period = 70F;
        float k = (float) (time % period) / period;
        float h = (0.5F - 0.5F * Mth.cos(k * Mth.TWO_PI)) * (BODY - 0.2F) + 0.1F;   // 上下に往復
        float band = 0.16F;
        FxVolume.cylinder(pose.last(), vc, 0.45F, top + h - band / 2, top + h + band / 2, 32, 2, CORE, 20, 230, 2.2F,
                (a, y) -> FxVolume.bump(y, top + h, band * 0.6F) * 0.6F + 0.4F);
        // 残光（帯の少し後ろに、淡い帯を2つ）
        float vel = Mth.sin(k * Mth.TWO_PI);
        for (int i = 1; i <= 2; i++) {
            float hy = h - Math.signum(vel) * i * 0.12F;
            if (hy < 0 || hy > BODY) continue;
            FxVolume.cylinder(pose.last(), vc, 0.45F, top + hy - 0.04F, top + hy + 0.04F, 32, 1, LIGHT, 0, (int) (120 * Math.abs(vel) / i), 2F, null);
        }
        // 台の上の六角の網の目（瞬く）
        float s = 0.11F;
        for (int q = -2; q <= 2; q++) {
            for (int r = -2; r <= 2; r++) {
                float x = s * 1.5F * q, z = s * 1.7320508F * (r + q / 2F);
                if (x * x + z * z > 0.36F * 0.36F) continue;
                float flick = 0.5F + 0.5F * AnimationTime.sin(time * 0.25 + FxVolume.hash(seed + q * 31L + r * 7L) * Mth.TWO_PI);
                hexCell(pose.last(), vc, x, top + 0.006F, z, s * 0.8F, LIGHT, (int) (25 + 90 * flick));
            }
        }
        // 立ち上る筋
        for (int i = 0; i < 12; i++) {
            float h0 = FxVolume.hash(seed * 19 + i), h1 = FxVolume.hash(seed * 23 + i);
            float t = (float) ((h0 + time * (0.01F + 0.008F * h1)) % 1F);
            float a = Mth.TWO_PI * i / 12;
            float y = top + t * BODY;
            Vec3 p = new Vec3(Mth.cos(a) * 0.46F, y, Mth.sin(a) * 0.46F);
            FxDraw.beam(pose.last(), vc, p, p.add(0, 0.25, 0), 0.015F, LIGHT, (int) (130 * Mth.sin(t * Mth.PI)));
        }
    }

    private static void hexCell(PoseStack.Pose last, VertexConsumer vc, float cx, float y, float cz, float r, int rgb, int alpha) {
        for (int k = 0; k < 6; k++) {
            float a0 = Mth.TWO_PI * k / 6, a1 = Mth.TWO_PI * (k + 1) / 6;
            FxVolume.v(vc, last, cx, y, cz, rgb, alpha / 3);
            FxVolume.v(vc, last, cx + Mth.cos(a0) * r, y, cz + Mth.sin(a0) * r, rgb, alpha);
            FxVolume.v(vc, last, cx + Mth.cos(a1) * r, y, cz + Mth.sin(a1) * r, rgb, alpha);
            FxVolume.v(vc, last, cx, y, cz, rgb, alpha / 3);
        }
    }
}
