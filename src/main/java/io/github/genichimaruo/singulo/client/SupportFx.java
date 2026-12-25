package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.genichimaruo.singulo.android.MedicAndroid;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * 支援型「メリス」の技の光（0.26.0）「六角の障壁」。平らな輪や板を使わず、殻・筒・ドーナツ・立体の十字を加算の光
 * （{@link JetForgeRenderTypes#GLOW}。並べ替えも深度もいらないので、重なってもちらつかない）で描く（{@link FxVolume}）。
 * <ul>
 * <li>障壁: 六角の網のように並んだ光の板の殻（輪郭ほど明るい）と、内側の淡い殻。張ると板が下から組み上がり、光の波が下から上へ
 *     渡り、板はそれぞれ少しずつ瞬く。消えるときは板がばらばらに抜ける</li>
 * <li>鼓舞: 板の模様の光の壁が足もとから2重に広がり、広がるほど低く淡くなる。壁の根もとには光の環</li>
 * <li>修理: ドローンから相手へ光の筋、相手の前に立体の十字が浮かんで回りながら上り、光の欠片が散る</li>
 * </ul>
 */
final class SupportFx {
    private static final int MINT = MedicAndroid.ACCENT, SHIELD = 0xE8FFF4, CROSS = 0x38F070, RALLY = 0xB4FF6A, LEAF = 0xE4FFC0;
    /** 鼓舞と修理の1回の光の長さ（tick）。 */
    static final int RALLY_LIFE = 30, HEAL_LIFE = 12;

    private SupportFx() {}

    private static VertexConsumer glow(MultiBufferSource buffers) {
        return GlowDepth.additive(buffers).getBuffer(JetForgeRenderTypes.GLOW);
    }

    /**
     * 障壁（pose の原点は張った相手の体のまん中）。h・w は相手の高さと幅、age は張ってからの tick、fade は消えるまでの割合（1 → 0）、
     * seed は板の抜ける順と瞬きを決める。
     */
    static void barrier(PoseStack pose, MultiBufferSource buffers, float h, float w, double time, float age, float fade, long seed) {
        VertexConsumer vc = glow(buffers);
        float r = Math.max(h * 0.62F, w * 0.9F) + 0.2F;
        float wave = (float) ((time % 50) / 50);
        float phase = (float) (time * 0.35 % (2 * Math.PI));
        PoseStack.Pose last = pose.last();
        FxVolume.tiledSphere(last, vc, r, 10, 20, 0.07F, SHIELD, 8, 170, 2.0F, (i, j, theta, phi) -> {
            float y = theta / Mth.PI;                                       // 0 = 上、1 = 下
            float appear = Mth.clamp((age - (1 - y) * 10) / 4F, 0, 1);     // 下から組み上がる
            float h0 = FxVolume.hash(seed * 7919 + i * 131L + j);
            float keep = Mth.clamp((fade - 0.9F * h0) * 10, 0, 1);         // 消えるときはばらばらに抜ける
            float ripple = 1 + 1.3F * FxVolume.bump(y, 1.15F - wave * 1.3F, 0.16F);
            float flicker = 0.82F + 0.18F * Mth.sin(phase + h0 * Mth.TWO_PI);
            float flash = age < 14 ? 1 + 1.5F * FxVolume.bump(y, 1 - age / 12F, 0.2F) : 1;
            return appear * keep * ripple * flicker * flash;
        });
        FxVolume.sphere(last, vc, r * 0.96F, 10, 20, MINT, 0, (int) (50 * fade), 3F, null);
    }

    /** 鼓舞（pose の原点は支援型の足もと）。since は鼓舞してからの tick（0〜{@link #RALLY_LIFE}）。 */
    static void rally(PoseStack pose, MultiBufferSource buffers, float since) {
        VertexConsumer vc = glow(buffers);
        float k = Mth.clamp(since / RALLY_LIFE, 0, 1), left = 1 - k;
        float ease = 1 - left * left;
        for (int wave = 0; wave < 2; wave++) {
            float r = (float) MedicAndroid.RALLY_RANGE * ease * (wave == 0 ? 1 : 0.62F);
            float height = (wave == 0 ? 1.6F : 1.0F) * (float) Math.pow(left, 0.7);
            if (height < 0.02F || r < 0.05F) continue;
            int cols = 56;
            float a0 = 1 - wave * 0.4F;
            FxVolume.cylinder(pose.last(), vc, r, 0, height, cols, 3, RALLY, (int) (12 * left * a0), (int) (190 * left * a0), 2F, (a, y) -> {
                int cell = (int) Math.floor(a / Mth.TWO_PI * cols), row = (int) Math.floor(y / height * 3 - 1e-3);
                float brick = (cell + row) % 2 == 0 ? 1 : 0.5F;
                return (1 - y / height) * brick;
            });
            FxVolume.torus(pose.last(), vc, r, 0.05F, 64, 6, LEAF, (int) (40 * left * a0), (int) (210 * left * a0), 1.5F, null);
        }
    }

    /**
     * 修理ドローンが直すときの光（pose の原点は支援型）。at はドローン、to は相手の体のまん中、since はその1回の光の tick
     * （0〜{@link #HEAL_LIFE}）、seed は欠片の散り方を決める。
     */
    static void heal(PoseStack pose, MultiBufferSource buffers, Vec3 at, Vec3 to, float since, float time, long seed) {
        VertexConsumer vc = glow(buffers);
        float k = Mth.clamp(since / HEAL_LIFE, 0, 1), left = 1 - k;
        FxDraw.beam(pose.last(), vc, at, to, 0.02F + 0.04F * left, MINT, (int) (170 * left));
        pose.pushPose();
        pose.translate(to.x, to.y + 0.1 + 0.35 * k, to.z);
        pose.mulPose(Axis.YP.rotationDegrees(time * 6));
        float s = 0.7F + 0.5F * (float) Math.sqrt(k);
        pose.scale(s, s, s);
        FxVolume.cross(pose.last(), vc, 0.22F, 0.09F, CROSS, (int) (60 * left), (int) (240 * left));
        pose.popPose();
        for (int i = 0; i < 8; i++) {
            float h0 = FxVolume.hash(seed * 17 + i), h1 = FxVolume.hash(seed * 29 + i);
            float a = Mth.TWO_PI * h0, up = h1 * 2 - 0.5F;
            Vec3 d = new Vec3(Mth.cos(a), up, Mth.sin(a)).normalize().scale(0.7 * Math.sqrt(k));
            float c = 0.035F * left;
            pose.pushPose();
            pose.translate(to.x + d.x, to.y + d.y, to.z + d.z);
            pose.mulPose(Axis.YP.rotationDegrees(time * 11 + i * 45));
            FxVolume.box(pose.last(), vc, -c, -c, -c, c, c, c, LEAF, (int) (90 * left), (int) (230 * left));
            pose.popPose();
        }
    }
}
