package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * 重力リフトの光（0.26.0）。リフトごとに画面で選ぶ3種類（{@link io.github.genichimaruo.singulo.gravity.GravityLiftBlockEntity#style}）。
 * pose は道の軸を y に向けた座標（原点はブロックのまん中、台の面は y = start、出口は y = end）。流れの速さ rate（今の段の速さ /
 * 3段目の速さ）で模様の流れる速さを変える。どれも平らな幕・輪の代わりに、筒・ドーナツ・立体の矢羽を加算の光で描く。
 * <ul>
 * <li>0「光の筒」（初め）: 縁ほど明るい筒（中身のある光の柱に見える）と、内側でらせんを描いて流れる光の帯、軸に沿って走る光の筋。
 *     台の面と出口は立体の環</li>
 * <li>1「環の列」: 道に沿って進む太い光の環（ドーナツ）の列と、3本のらせんの案内の管、回りながら上る結晶の粒</li>
 * <li>2「六角の導管」: 六角柱の稜の光と、面に並んだ六角の網の目が流れの向きへ波のように光る。中を立体の矢羽が進む</li>
 * </ul>
 */
final class LiftFx {
    private LiftFx() {}

    private static float edgeFade(float y, float start, float end) {
        return Mth.clamp(Math.min((y - start) * 2.5F, (end - y) * 1.2F), 0F, 1F);
    }

    static void render(int style, PoseStack pose, VertexConsumer vc, float start, float end, int color, int core, int dir, double time,
                       float rate, long seed) {
        float span = end - start;
        double flow = time * rate;
        switch (style) {
            case 0 -> column(pose, vc, start, end, span, color, core, dir, flow, time, seed);
            case 1 -> rings(pose, vc, start, end, span, color, core, dir, flow, time, seed);
            default -> hex(pose, vc, start, end, span, color, core, dir, flow, time, seed);
        }
    }

    private static void column(PoseStack pose, VertexConsumer vc, float start, float end, float span, int color, int core, int dir, double flow,
                               double time, long seed) {
        int rows = Math.max(2, (int) (span * 2));
        // 外の筒（縁ほど明るい）
        FxVolume.cylinder(pose.last(), vc, 0.46F, start, end, 28, rows, color, 4, 120, 2.4F, (a, y) -> edgeFade(y, start, end));
        // 内側のらせんの帯（流れの向きへ進む）
        int inner = Math.max(4, (int) (span * 6));
        FxVolume.cylinder(pose.last(), vc, 0.3F, start, end, 24, inner, core, 0, 150, 1.4F, (a, y) -> {
            double phase = (y - flow * 0.06 * dir) * 1.2F + a / Mth.TWO_PI * 2;
            float band = FxVolume.bump((float) (phase - Math.floor(phase)), 0.5F, 0.22F);
            return band * edgeFade(y, start, end);
        });
        // 軸に沿って走る光の筋
        int streaks = Math.min(48, (int) (span * 3) + 6);
        for (int i = 0; i < streaks; i++) {
            float h0 = FxVolume.hash(seed * 31 + i), h1 = FxVolume.hash(seed * 57 + i), h2 = FxVolume.hash(seed * 91 + i);
            float k = (float) (((h0 + flow * (0.012F + 0.01F * h1) * dir) % 1F + 1F) % 1F);
            float y = start + k * span;
            float len = 0.35F + 0.4F * h2;
            float fade = edgeFade(y, start, end) * edgeFade(y - len * dir, start, end);
            if (fade <= 0.02F) continue;
            float a = h1 * Mth.TWO_PI, r = 0.08F + 0.3F * h2;
            Vec3 head = new Vec3(Mth.cos(a) * r, y, Mth.sin(a) * r);
            FxDraw.beam(pose.last(), vc, head, head.add(0, -len * dir, 0), 0.02F, core, (int) (150 * fade));
        }
        // 台の面と出口の立体の環
        float breathe = 0.8F + 0.2F * AnimationTime.sin(time * 0.15);
        ring(pose, vc, start + 0.02F, 0.4F, 0.045F, color, (int) (230 * breathe));
        ring(pose, vc, start + 0.02F, 0.22F, 0.03F, core, (int) (200 * breathe));
        ring(pose, vc, end, 0.42F, 0.03F, core, (int) (150 * breathe));
    }

    private static void rings(PoseStack pose, VertexConsumer vc, float start, float end, float span, int color, int core, int dir, double flow,
                              double time, long seed) {
        // 進む環（1ブロックに1つ）
        int count = Math.max(1, (int) span);
        float shift = (float) ((flow * 0.05) % 1F);
        for (int i = 0; i < count; i++) {
            float k = ((dir > 0 ? i + shift : count - i - shift) % count + count) % count / count;
            float y = start + k * span;
            float fade = edgeFade(y, start, end);
            if (fade <= 0.02F) continue;
            float swell = 1F + 0.1F * Mth.sin(k * Mth.PI);
            ring(pose, vc, y, 0.36F * swell, 0.055F, color, (int) (230 * fade));
        }
        // 3本のらせんの案内の管
        int steps = Math.max(10, (int) (span * 10));
        for (int strand = 0; strand < 3; strand++) {
            Vec3 prev = null;
            for (int i = 0; i <= steps; i++) {
                float y = start + span * i / steps;
                float a = y * Mth.TWO_PI / 5F + strand * Mth.TWO_PI / 3 + AnimationTime.radians(time * 0.01);
                Vec3 p = new Vec3(Mth.cos(a) * 0.45F, y, Mth.sin(a) * 0.45F);
                if (prev != null) {
                    FxDraw.beam(pose.last(), vc, prev, p, 0.035F, core, (int) (70 * edgeFade(y, start, end)));
                }
                prev = p;
            }
        }
        // 回りながら上る結晶の粒
        int motes = Math.min(64, (int) (span * 3));
        for (int i = 0; i < motes; i++) {
            float h0 = FxVolume.hash(seed * 13 + i), h1 = FxVolume.hash(seed * 29 + i), h2 = FxVolume.hash(seed * 47 + i);
            float k = (float) (((h0 + flow * (0.012F + 0.014F * h1) * dir) % 1F + 1F) % 1F);
            float y = start + k * span;
            float fade = edgeFade(y, start, end);
            if (fade <= 0.05F) continue;
            float a = h2 * Mth.TWO_PI + AnimationTime.radians(time * 0.03) * dir, r = 0.06F + 0.26F * h1;
            pose.pushPose();
            pose.translate(Mth.cos(a) * r, y, Mth.sin(a) * r);
            pose.mulPose(Axis.YP.rotationDegrees(AnimationTime.degrees(time * 6) + i * 25));
            FxDraw.octahedron(pose.last(), vc, 0.035F, 0.06F, core, (int) (220 * fade));
            pose.popPose();
        }
        float breathe = 0.8F + 0.2F * AnimationTime.sin(time * 0.15);
        ring(pose, vc, start + 0.03F, 0.42F, 0.06F, color, (int) (240 * breathe));
        FxVolume.cylinder(pose.last(), vc, 0.3F, start, start + 0.25F, 24, 2, core, 0, (int) (170 * breathe), 2F,
                (a, y) -> 1 - (y - start) / 0.25F);
    }

    private static void hex(PoseStack pose, VertexConsumer vc, float start, float end, float span, int color, int core, int dir, double flow,
                            double time, long seed) {
        float r = 0.45F;
        Vec3[] corner = new Vec3[6];
        for (int k = 0; k < 6; k++) {
            float a = Mth.TWO_PI * k / 6 + Mth.PI / 6;
            corner[k] = new Vec3(Mth.cos(a) * r, 0, Mth.sin(a) * r);
        }
        // 稜の光
        for (int k = 0; k < 6; k++) {
            FxDraw.beam(pose.last(), vc, corner[k].add(0, start, 0), corner[k].add(0, end, 0), 0.022F, core, 110);
        }
        // 面の網の目（各面に横2つ、1ブロックに4段）
        int rows = Math.max(1, (int) (span * 4));
        float rowH = span / rows;
        for (int face = 0; face < 6; face++) {
            Vec3 a = corner[face], b = corner[(face + 1) % 6];
            Vec3 n = a.add(b).normalize();
            for (int row = 0; row < rows; row++) {
                float y0 = start + row * rowH, y1 = y0 + rowH;
                float yc = (y0 + y1) / 2;
                float fade = edgeFade(yc, start, end);
                if (fade <= 0.02F) continue;
                double phase = (yc - flow * 0.05 * dir) * 0.8F;
                float wave = FxVolume.bump((float) (phase - Math.floor(phase)), 0.5F, 0.25F);
                for (int col = 0; col < 2; col++) {
                    float flick = 0.6F + 0.4F * AnimationTime.sin(time * 0.2 + FxVolume.hash(seed + face * 97L + row * 13L + col) * Mth.TWO_PI);
                    int alpha = (int) ((18 + 150 * wave) * flick * fade);
                    Vec3 p0 = a.lerp(b, col / 2.0 + 0.06), p1 = a.lerp(b, (col + 1) / 2.0 - 0.06);
                    cell(pose.last(), vc, p0, p1, y0 + rowH * 0.08F, y1 - rowH * 0.08F, n, color, alpha);
                }
            }
        }
        // 中を進む立体の矢羽（1ブロックに1つ）
        int count = Math.max(1, (int) span);
        float shift = (float) ((flow * 0.05) % 1F);
        for (int i = 0; i < count; i++) {
            float k = ((dir > 0 ? i + shift : count - i - shift) % count + count) % count / count;
            float y = start + k * span;
            float fade = edgeFade(y, start, end);
            if (fade <= 0.02F) continue;
            pose.pushPose();
            pose.translate(0, y, 0);
            if (dir < 0) pose.mulPose(Axis.XP.rotationDegrees(180));
            for (int arm = 0; arm < 3; arm++) {
                pose.pushPose();
                pose.mulPose(Axis.YP.rotationDegrees(arm * 120 + AnimationTime.degrees(time * 0.8)));
                FxDraw.beam(pose.last(), vc, new Vec3(0, 0.12, 0), new Vec3(0.24, -0.06, 0), 0.05F, core, (int) (170 * fade));
                pose.popPose();
            }
            pose.popPose();
        }
        // 台の面の六角の縁
        float breathe = 0.8F + 0.2F * AnimationTime.sin(time * 0.15);
        for (int k = 0; k < 6; k++) {
            FxDraw.beam(pose.last(), vc, corner[k].add(0, start + 0.02, 0), corner[(k + 1) % 6].add(0, start + 0.02, 0), 0.05F, color,
                    (int) (220 * breathe));
            FxDraw.beam(pose.last(), vc, corner[k].scale(0.5).add(0, start + 0.02, 0), corner[(k + 1) % 6].scale(0.5).add(0, start + 0.02, 0),
                    0.035F, core, (int) (180 * breathe));
        }
    }

    /** 筒の面の網の目1つ（縁ほど明るい）。 */
    private static void cell(PoseStack.Pose last, VertexConsumer vc, Vec3 p0, Vec3 p1, float y0, float y1, Vec3 n, int rgb, int alpha) {
        float nx = (float) n.x, nz = (float) n.z;
        float[][] pts = {{(float) p0.x, y0, (float) p0.z}, {(float) p1.x, y0, (float) p1.z}, {(float) p1.x, y1, (float) p1.z}, {(float) p0.x, y1, (float) p0.z}};
        for (float[] p : pts) {
            FxVolume.v(vc, last, p[0], p[1], p[2], rgb, FxVolume.fresnel(last, p[0], p[1], p[2], nx, 0, nz, alpha / 3, alpha, 1.5F));
        }
    }

    /** 道の軸のまわりの立体の環（高さ y）。 */
    private static void ring(PoseStack pose, VertexConsumer vc, float y, float big, float small, int rgb, int alpha) {
        pose.pushPose();
        pose.translate(0, y, 0);
        FxVolume.torus(pose.last(), vc, big, small, 40, 8, rgb, alpha / 5, alpha, 1.6F, null);
        pose.popPose();
    }
}
