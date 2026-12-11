package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.machine.ShieldTowerBlockEntity;
import io.github.genichimaruo.singulo.raid.RaidCommanderGoal;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * 防衛戦の部隊の、まわりに描く光（0.27.0。これまではサーバーの粒子）。足もとを原点にしたワールドの向きで描く。
 * <ul>
 *   <li>指揮官の吸い取り（{@link RuinAndroid#RAID_FX_DRAIN}）: 胸からシールドのドームの縁へ伸びる紅い光の線。
 *       縁から指揮官へ、光の粒が流れ込む。縁の触れた所が光る</li>
 *   <li>指揮官の増援の合図（{@link RuinAndroid#RAID_FX_CALL}）: 足もとで回りながら広がる刻みの輪と、空へ伸びる合図の光。
 *       合図が終わりに近づくほど明るく、輪が上へ打ち上がる</li>
 *   <li>破砕型の振り切りの構え（{@link RuinAndroid#RAID_FX_SHRUG}）: 足もとで速く回る橙の刻みの輪と、体を包む熱の殻</li>
 * </ul>
 * どれも空や雲を背にするので、雲と天気のあとで描く光（{@link FxDraw#lateGlow}・{@link GlowDepth#additive}）で描く。
 */
final class AndroidRaidFx {
    static final int CRIMSON = 0xFF4A6A, PALE = 0xFFD0DA, AMBER = 0xFFA040;

    private AndroidRaidFx() {}

    static void render(RuinAndroid android, float partialTick, PoseStack pose, MultiBufferSource buffers) {
        if (android.isInvisible() || !android.isAlive()) {
            return;
        }
        boolean drain = android.raidFx(RuinAndroid.RAID_FX_DRAIN), call = android.raidFx(RuinAndroid.RAID_FX_CALL),
                shrug = android.raidFx(RuinAndroid.RAID_FX_SHRUG);
        if (!drain && !call && !shrug) {
            return;
        }
        float t = android.tickCount + partialTick;
        if (drain) drain(android, partialTick, pose, buffers, t);
        if (call) call(android, pose, buffers, t);
        if (shrug) shrug(android, pose, buffers, t);
    }

    /** 胸からドームの縁へ伸びる光の線と、縁から流れ込む光の粒。 */
    private static void drain(RuinAndroid android, float partialTick, PoseStack pose, MultiBufferSource buffers, float t) {
        Vec3 base = android.getPosition(partialTick);
        Vec3 from = new Vec3(0, android.getBbHeight() * 0.6, 0);
        Vec3 center = Vec3.atCenterOf(android.raidLink()).subtract(base);
        Vec3 toward = center.subtract(from);
        double len = toward.length() - ShieldTowerBlockEntity.radius();
        if (len <= 0.2 || len > 32) {
            return;
        }
        Vec3 to = from.add(toward.normalize().scale(len));
        float flicker = 0.8F + 0.2F * Mth.sin(t * 1.3F);
        VertexConsumer late = FxDraw.lateGlow(buffers);
        FxDraw.beam(pose.last(), late, from, to, 0.28F, CRIMSON, (int) (90 * flicker));
        FxDraw.beam(pose.last(), late, from, to, 0.07F, PALE, (int) (220 * flicker));
        VertexConsumer glow = GlowDepth.additive(buffers).getBuffer(JetForgeRenderTypes.GLOW);
        for (int i = 0; i < 4; i++) {                                   // 縁から胸へ流れ込む光の粒
            float k = ((t * 0.06F) + i / 4F) % 1;
            ball(pose, glow, to.add(from.subtract(to).scale(k)), 0.09F, CRIMSON, (int) (200 * Mth.sin(k * Mth.PI)));
        }
        ball(pose, glow, to, 0.3F + 0.08F * flicker, CRIMSON, (int) (170 * flicker));   // 縁の触れた所
        ball(pose, glow, from, 0.16F, PALE, (int) (150 * flicker));
    }

    /** 足もとで回りながら広がる刻みの輪と、空へ伸びる合図の光。 */
    private static void call(RuinAndroid android, PoseStack pose, MultiBufferSource buffers, float t) {
        float p = android.clientCallStart < 0 ? 0 : Mth.clamp((t - android.clientCallStart) / RaidCommanderGoal.CALL_TICKS, 0, 1);
        float pulse = 0.75F + 0.25F * Mth.sin(t * (0.3F + 0.6F * p));
        VertexConsumer late = FxDraw.lateGlow(buffers);
        pose.pushPose();
        pose.translate(0, 0.06, 0);
        float r = 1.2F + p;
        int a = (int) ((120 + 120 * p) * pulse);
        for (int i = 0; i < 12; i++) {                                   // 刻みの輪（回る）
            float from = i * 30 + t * 4;
            FxDraw.sector(pose.last(), late, r - 0.12F, r, from, from + 18, CRIMSON, a, a);
        }
        FxDraw.ring(pose.last(), late, r * 0.55F, r * 0.55F + 0.05F, PALE, a / 2, a / 2);
        pose.popPose();
        Vec3 head = new Vec3(0, android.getBbHeight() + 0.2, 0);
        float height = 6 + 14 * p;
        FxDraw.beam(pose.last(), late, head, head.add(0, height, 0), 0.18F + 0.2F * p, CRIMSON, (int) ((80 + 120 * p) * pulse));
        FxDraw.beam(pose.last(), late, head, head.add(0, height * 0.7, 0), 0.05F, PALE, (int) ((120 + 120 * p) * pulse));
        float rise = (t * 0.05F) % 1;                                    // 合図の光を上る輪
        pose.pushPose();
        pose.translate(0, head.y + rise * height, 0);
        float rr = 0.5F + 0.4F * rise;
        FxDraw.ring(pose.last(), late, rr - 0.08F, rr, CRIMSON, (int) (200 * (1 - rise)), (int) (120 * (1 - rise)));
        pose.popPose();
    }

    /** 破砕型の振り切りの構え: 足もとで速く回る橙の刻みの輪と、体を包む熱の殻。 */
    private static void shrug(RuinAndroid android, PoseStack pose, MultiBufferSource buffers, float t) {
        float pulse = 0.6F + 0.4F * Mth.sin(t * 0.9F);
        VertexConsumer late = FxDraw.lateGlow(buffers);
        pose.pushPose();
        pose.translate(0, 0.06, 0);
        int a = (int) (210 * pulse);
        for (int i = 0; i < 8; i++) {
            float from = i * 45 - t * 9;
            FxDraw.sector(pose.last(), late, 0.75F, 0.95F, from, from + 26, AMBER, a, a / 3);
        }
        pose.popPose();
        VertexConsumer glow = GlowDepth.additive(buffers).getBuffer(JetForgeRenderTypes.GLOW);
        pose.pushPose();
        pose.translate(0, android.getBbHeight() * 0.5, 0);
        FxVolume.sphere(pose.last(), glow, android.getBbHeight() * 0.62F, 10, 20, AMBER, (int) (12 * pulse), (int) (110 * pulse), 2.2F, null);
        pose.popPose();
    }

    private static void ball(PoseStack pose, VertexConsumer vc, Vec3 at, float r, int rgb, int alpha) {
        if (alpha <= 0) return;
        pose.pushPose();
        pose.translate(at.x, at.y, at.z);
        FxVolume.sphere(pose.last(), vc, r, 6, 12, rgb, alpha / 3, alpha, 1.6F, null);
        pose.popPose();
    }
}
