package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.android.ScytheAndroid;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 大鎌型「エクリプス」の装備と技の見た目: 頭の後ろの黒い光輪、大鎌、手のひらの小さな日食、皆既の黒い太陽。
 * 黒い所は暗い金属、白い縁は陰をつけない光で描く（昼でも日食の縁のように見える）。
 */
final class ScytheGear {
    private static final int POLE = 0x35313E, WRAP = 0x1B1820, STEEL = 0x8E8A98, BLADE = 0x1A1720, BLADE_HI = 0x2A2632;
    private static final int RIM = ScytheAndroid.ACCENT, GOLD = 0xFFD98A, WHITE = 0xFFFFFF, VOID = 0x030205;
    /** 柄の下の端と上の端、刃の長さ（ブロック。原点は右手）。 */
    private static final float BUTT = -0.62F, TOP = 1.12F, BLADE_LENGTH = 1.02F;
    /** 手のひらの日食の位置（胴の座標、1/16）。左手はこのすぐ下に来る。 */
    static final Vector3f PALM = new Vector3f(3.4F, -3.4F, -5.8F);

    private ScytheGear() {}

    private static float ease(float x) {
        x = Mth.clamp(x, 0, 1);
        return x * x * (3 - 2 * x);
    }

    /**
     * 大鎌の出し入れ。割合 out（1 で出しきった姿）だけで決まるので、途中で引き返してもつながる。
     * しまうとき: 刃が三日月のように欠け、柄が両端から縮んで、手の中の小さな日食に吸われる。日食が閉じて腕が下りる。出すときは逆。
     */
    record Drawn(float out, float blade, float shaft, float eclipse, float arm, float gaze) {
        private static final float BLADE_FROM = 0.46F, BLADE_SPAN = 0.42F, SHAFT_FROM = 0.2F, SHAFT_SPAN = 0.36F;

        static Drawn at(float out) {
            return new Drawn(out, ease((out - BLADE_FROM) / BLADE_SPAN), ease((out - SHAFT_FROM) / SHAFT_SPAN),
                    ease((out - 0.04F) / 0.18F) * (1 - ease((out - 0.62F) / 0.24F)), ease((out - 0.01F) / 0.27F),
                    ease((out - 0.08F) / 0.2F) * (1 - ease((out - 0.72F) / 0.24F)));
        }
    }

    /** 光輪・刃の縁の明るさ。 */
    private static float glow(ScytheAndroid a, float t, float age) {
        return switch (a.state()) {
            case RuinAndroid.STATE_LOW_POWER -> 0.25F;
            case ScytheAndroid.STATE_REAP_WINDUP -> 0.9F + 0.4F * ease(t / ScytheAndroid.REAP_WINDUP);
            case ScytheAndroid.STATE_REAP, ScytheAndroid.STATE_HOOK, ScytheAndroid.STATE_TOTALITY_CUT, ScytheAndroid.STATE_RISE,
                    ScytheAndroid.STATE_SHADOW_CUT, ScytheAndroid.STATE_GRAND, ScytheAndroid.STATE_GRAND_CUT -> 1.35F;
            case ScytheAndroid.STATE_GRAND_CALL -> 0.9F + 0.45F * ease(t / ScytheAndroid.GRAND_CALL);
            case ScytheAndroid.STATE_TOTALITY -> 1 + 0.45F * ease(t / a.totalityTicks());
            default -> 0.85F + 0.07F * Mth.sin(age * 0.11F);
        };
    }

    static void renderGear(AndroidModel m, PoseStack pose, MultiBufferSource buffers, int light, ScytheAndroid a, float pt, float age) {
        if (m.scytheGrip == null || !a.printed()) return;
        float t = a.stateTime(pt), glow = glow(a, t, age);
        halo(m, pose, buffers, light, a, glow, age);
        waistRings(m, pose, buffers, light, a, t, glow);
        Drawn drawn = Drawn.at(a.scytheOut(pt));
        if (drawn.out > 0.01F) {
            pose.pushPose();
            m.toBlade(pose);
            m.scytheGrip.translateAndRotate(pose);
            float k = 1 / AndroidRenderer.SCALE;
            pose.scale(k, k, k);                       // ここからはブロックの長さで描く
            if (drawn.shaft > 0.01F) scythe(pose, buffers, light, glow, drawn.shaft, drawn.blade);
            if (drawn.out < 1) drawing(pose, buffers, drawn, age);
            pose.popPose();
        }
        if (a.state() == ScytheAndroid.STATE_PLAY) {
            float k = ease((t - 10) / 12) * (1 - ease((t - ScytheAndroid.PLAY + 14) / 10));
            if (k > 0.01F) {
                pose.pushPose();
                m.toTorso(pose);
                pose.translate(PALM.x / 16, (PALM.y - 3.2F - 0.35F * Mth.sin(age * 0.12F)) / 16, PALM.z / 16);
                eclipse(faceCamera(pose), buffers, new Quaternionf(), 0.075F * k, k, age, false);
                pose.popPose();
            }
        }
    }

    // ------------------------------------------------------------------ 大鎌の出し入れ

    /** 出し入れの光: 刃を走る輝き、欠けた所から手へ流れる光の筋、手の中の日食、閉じる（開く）瞬間のダイヤモンドリング。 */
    private static void drawing(PoseStack pose, MultiBufferSource buffers, Drawn d, float age) {
        VertexConsumer vc = AndroidWeaponLight.buffer(buffers, AndroidWeaponLight.Layer.GLOW);
        PoseStack.Pose p = pose.last();
        float drop = TOP * (d.shaft - 1), slim = slim(d.blade);
        // 刃を付け根から先へ走る輝き
        float run = (d.out - 0.8F) / 0.2F;
        if (run > 0) {
            for (int i = 0; i < 10; i++) {
                float u0 = Mth.clamp(run * 1.3F - 0.3F + i * 0.03F, 0, 1), u1 = Mth.clamp(run * 1.3F - 0.3F + (i + 1) * 0.03F, 0, 1);
                if (u1 <= u0) continue;
                int alpha = (int) (255 * Mth.sin(Mth.PI * (i + 0.5F) / 10) * Mth.sin(Mth.PI * Math.min(1, run)));
                float x0 = backX(u0 * d.blade), x1 = backX(u1 * d.blade), y0 = backY(u0 * d.blade), y1 = backY(u1 * d.blade);
                float i0 = y0 - width(u0) * slim, i1 = y1 - width(u1) * slim;
                for (int side = -1; side <= 1; side += 2) {
                    quad(p, vc, x0, y0, side * 0.02F, x1, y1, side * 0.02F, RIM, alpha / 2, x1, i1 - 0.05F, side * 0.02F, x0, i0 - 0.05F, side * 0.02F, WHITE, alpha);
                }
            }
        }
        // 欠けていく刃先と、縮む柄の両端の光
        spark(pose, vc, backX(d.blade), backY(d.blade) + drop, between(d.blade));
        spark(pose, vc, 0, TOP * d.shaft, 0.7F * between(d.shaft));
        spark(pose, vc, 0, BUTT * d.shaft, 0.7F * between(d.shaft));
        // 光の筋: 消えた所から、柄をめぐりながら手の中へ
        int count = 26;
        for (int i = 0; i < count; i++) {
            boolean blade = i < 12;
            float at = blade ? (i + 0.5F) / 12 : (i - 11.5F) / 14, leave = blade ? Drawn.BLADE_FROM + Drawn.BLADE_SPAN * at : Drawn.SHAFT_FROM + 0.04F + Drawn.SHAFT_SPAN * at;
            float gone = (leave - d.out) / 0.26F;
            if (gone <= 0 || gone >= 1) continue;
            float x = blade ? backX(at) : 0, y = blade ? backY(at) - width(at) * 0.5F : (i % 3 == 0 ? BUTT : TOP) * at;
            int alpha = (int) (230 * Mth.sin(Mth.PI * Math.min(1, gone * 1.05F)));
            streak(p, vc, inward(x, y, i, gone - 0.16F), inward(x, y, i, gone), 0.013F, i % 3 == 0 ? WHITE : i % 3 == 1 ? GOLD : RIM, Math.max(0, alpha));
        }
        PoseStack facing = faceCamera(pose);
        float flash = Mth.clamp((d.out - 0.03F) / 0.2F, 0, 1);
        if (d.eclipse > 0.01F) eclipse(facing, buffers, new Quaternionf(), 0.092F * d.eclipse, d.eclipse, age, false);
        if (flash > 0 && flash < 1) {
            float k = Mth.sin(Mth.PI * flash);
            VertexConsumer light = AndroidWeaponLight.buffer(buffers, AndroidWeaponLight.Layer.GLOW);
            FxDraw.flare(facing, light, new Quaternionf(), 0.75F * k, 0.035F * k, 24, WHITE, (int) (230 * k));
            FxDraw.flare(facing, light, new Quaternionf(), 0.4F * k, 0.03F * k, 114, GOLD, (int) (190 * k));
            float r = 0.12F + 0.3F * (1 - flash);
            band(facing.last(), light, r, r + 0.025F, 0, WHITE, (int) (150 * k), RIM, 0);
        }
    }

    /** 0 と 1 で 0、途中で 1 に近い。 */
    private static float between(float x) {
        return Math.min(1, 5 * x * (1 - x));
    }

    /** 切り口の小さな光: 丸い光と、斜めの十字の光芒。 */
    private static void spark(PoseStack pose, VertexConsumer vc, float x, float y, float k) {
        if (k < 0.05F) return;
        pose.pushPose();
        pose.translate(x, y, 0);
        PoseStack facing = faceCamera(pose);
        pose.popPose();
        Quaternionf flat = new Quaternionf();
        band(facing.last(), vc, 0, 0.022F * k, 0, WHITE, 255, WHITE, (int) (200 * k));
        band(facing.last(), vc, 0.022F * k, 0.1F * k, 0, GOLD, (int) (150 * k), GOLD, 0);
        FxDraw.flare(facing, vc, flat, 0.42F * k, 0.02F, 24, WHITE, (int) (230 * k));
        FxDraw.flare(facing, vc, flat, 0.24F * k, 0.018F, 114, GOLD, (int) (200 * k));
    }

    /** 大鎌の (x, y) を離れた光が、gone（0〜1）だけ手（原点）へ巻き込まれた位置。 */
    private static Vec3 inward(float x, float y, int i, float gone) {
        gone = Mth.clamp(gone, 0, 1);
        float left = 1 - gone * gone, swirl = 0.16F * Mth.sin(Mth.PI * gone), ang = i * 2.399F + 5 * gone;
        return new Vec3(x * left * (1 - 0.35F * gone) + swirl * Mth.cos(ang), y * left, swirl * Mth.sin(ang));
    }

    // ------------------------------------------------------------------ 月輪（腰の後ろの一対の円刃）

    /** 円刃の外の半径（1/16 ブロック）と、飛ぶときの大きさ（ブロック）。 */
    private static final float RING = 2.7F, RING_FLYING = 1.45F / 16;

    /** 腰の後ろに左右へ張り出して留まる円刃。投げる前と受けた後は左手に、飛んでいる間はどちらにもない。 */
    private static void waistRings(AndroidModel m, PoseStack pose, MultiBufferSource buffers, int light, ScytheAndroid a, float t, float glow) {
        boolean throwing = a.state() == ScytheAndroid.STATE_RINGS;
        pose.pushPose();
        m.toHips(pose);
        pose.scale(1 / 16F, 1 / 16F, 1 / 16F);
        FxDraw.box(pose, buffers.getBuffer(net.minecraft.client.renderer.rendertype.RenderTypes.entityCutout(FxDraw.WHITE)), -2.6F, -3, 2, 2.6F, -1.9F, 2.7F, light, BLADE_HI);          // 腰の後ろの金具
        for (int side = -1; side <= 1; side += 2) {
            pose.pushPose();
            pose.translate(side * 2.5F, -2.4F, 2.4F);
            pose.mulPose(Axis.YP.rotationDegrees(side * -38));
            FxDraw.box(pose, buffers.getBuffer(net.minecraft.client.renderer.rendertype.RenderTypes.entityCutout(FxDraw.WHITE)), Math.min(0, side * 1.6F), -0.35F, -0.35F, Math.max(0, side * 1.6F), 0.35F, 0.35F, light, STEEL);
            if (!throwing || t < 4.2F || t > ScytheAndroid.RINGS_CATCH + 5.5F) {
                pose.translate(side * 3, 0.5F, 0.5F);
                pose.mulPose(Axis.ZP.rotationDegrees(side * 90 + 90));
                ring(pose, buffers, light, glow, false);
            }
            pose.popPose();
        }
        pose.popPose();
        if (throwing && (t >= 4.2F && t < ScytheAndroid.RINGS_THROW || t > ScytheAndroid.RINGS_CATCH && t <= ScytheAndroid.RINGS_CATCH + 5.5F)) {
            pose.pushPose();
            m.toTorso(pose);
            m.armL.translateAndRotate(pose);
            m.forearmL.translateAndRotate(pose);
            pose.scale(1 / 16F, 1 / 16F, 1 / 16F);
            for (int side = -1; side <= 1; side += 2) {
                pose.pushPose();
                pose.translate(side * 0.5F, 6.6F, 0);
                pose.mulPose(Axis.YP.rotationDegrees(90 + side * 14));
                ring(pose, buffers, light, glow, false);
                pose.popPose();
            }
            pose.popPose();
        }
    }

    /**
     * 円刃1枚（XY 平面、原点が中心、長さは 1/16）。内側の穴を寄せて、片側が太い三日月形にする。外の縁は白く光る。
     * 描画の種類を切り替えると前のバッファは閉じるので、刃・縁・光を1つずつ描ききる。
     */
    private static void ring(PoseStack pose, MultiBufferSource buffers, int light, float glow, boolean flying) {
        PoseStack.Pose p = pose.last();
        VertexConsumer body = buffers.getBuffer(net.minecraft.client.renderer.rendertype.RenderTypes.entityCutout(FxDraw.WHITE));
        int seg = 28, rim = scale(RIM, 0.3F + 0.7F * glow), alpha = (int) Math.min(210, (flying ? 150 : 80) * glow);
        float hole = 1.75F, off = 0.55F, z = 0.22F;
        for (int i = 0; i < seg; i++) {
            float u = Mth.TWO_PI * i / seg, v = Mth.TWO_PI * (i + 1) / seg;
            float su = Mth.sin(u), cu = Mth.cos(u), sv = Mth.sin(v), cv = Mth.cos(v);
            for (int side = -1; side <= 1; side += 2) {
                plate(p, body, light, i % 7 == 0 ? BLADE_HI : BLADE, side, su * hole, cu * hole + off, side * z, sv * hole, cv * hole + off, side * z,
                        sv * RING, cv * RING, side * z * 0.5F, su * RING, cu * RING, side * z * 0.5F);
            }
        }
        VertexConsumer shine = buffers.getBuffer(AndroidRenderer.Shine.TYPE);
        for (int i = 0; i < seg; i++) {
            float u = Mth.TWO_PI * i / seg, v = Mth.TWO_PI * (i + 1) / seg;
            float su = Mth.sin(u), cu = Mth.cos(u), sv = Mth.sin(v), cv = Mth.cos(v);
            for (int side = -1; side <= 1; side += 2) {
                quad(p, shine, su * RING, cu * RING, side * z * 0.5F, sv * RING, cv * RING, side * z * 0.5F, rim, 255,
                        sv * (RING + 0.3F), cv * (RING + 0.3F), 0, su * (RING + 0.3F), cu * (RING + 0.3F), 0, rim, 255);
            }
        }
        VertexConsumer fx = flying ? GlowDepth.additive(buffers).getBuffer(JetForgeRenderTypes.GLOW)
                : AndroidWeaponLight.buffer(buffers, AndroidWeaponLight.Layer.GLOW);
        band(p, fx, RING + 0.25F, RING + (flying ? 2 : 1.1F), 0, RIM, alpha, GOLD, 0);
    }

    /** 飛んでいる円刃: 寝かせて回しながら、通った道に光の尾を引く。pose の原点は体の足元。 */
    private static void flyingRings(ScytheAndroid a, float pt, float t, PoseStack pose, MultiBufferSource buffers, int light) {
        if (t < ScytheAndroid.RINGS_THROW || t > ScytheAndroid.RINGS_CATCH) return;
        Vec3 feet = a.getPosition(pt);
        if (a.core().distanceToSqr(feet) > 400) return;                 // 位置がまだ届いていない
        for (int side = -1; side <= 1; side += 2) {
            VertexConsumer vc = GlowDepth.additive(buffers).getBuffer(JetForgeRenderTypes.GLOW);
            Vec3 at = a.ringAt(side, t).subtract(feet), next = at;
            int n = 9;
            for (int i = 1; i <= n; i++) {
                float past = t - i * 0.5F;
                if (past < ScytheAndroid.RINGS_THROW) break;
                Vec3 was = a.ringAt(side, past).subtract(feet);
                ribbon(pose.last(), vc, next, was, 0.1F * (1 - (i - 1F) / n), 0.1F * (1 - i / (float) n), RIM, (int) (120 * (1 - (i - 1F) / n)), (int) (120 * (1 - i / (float) n)));
                next = was;
            }
            pose.pushPose();
            pose.translate(at.x, at.y, at.z);
            pose.mulPose(Axis.ZP.rotationDegrees(side * 12));
            pose.mulPose(Axis.YP.rotationDegrees(side * t * 66));
            pose.mulPose(Axis.XP.rotationDegrees(90));
            pose.scale(RING_FLYING, RING_FLYING, RING_FLYING);
            ring(pose, buffers, light, 1.3F, true);
            pose.popPose();
        }
    }

    // ------------------------------------------------------------------ 影渡り

    /** 黒い円へ沈んでいる割合（0 で立っていて、1 で見えない）。 */
    static float sunk(ScytheAndroid a, float pt) {
        float t = a.stateTime(pt);
        return switch (a.state()) {
            case ScytheAndroid.STATE_SHADOW -> ease((t - 3) / 6);
            // 移った直後は、手元の位置がまだ追い付いていないので、隠したまま待つ
            case ScytheAndroid.STATE_SHADOW_CUT -> 1 - ease((t - 2.6F) / 3);
            default -> 0;
        };
    }

    /** 足元の黒い円と、日食の縁の光。 */
    private static void shadowDisc(ScytheAndroid a, float t, float age, PoseStack pose, MultiBufferSource buffers) {
        boolean sinking = a.state() == ScytheAndroid.STATE_SHADOW;
        float k = sinking ? ease(t / 3.5F) * (1 - ease((t - 9) / 2)) : ease((t - 2.2F) / 1.4F) * (1 - ease((t - 7) / 4));
        if (k < 0.02F) return;
        float r = 0.85F * k;
        pose.pushPose();
        pose.translate(0, 0.025, 0);
        FxDraw.ring(pose.last(), buffers.getBuffer(net.minecraft.client.renderer.rendertype.RenderTypes.entityCutout(FxDraw.WHITE)), 0, r, VOID, 255, 255);
        VertexConsumer vc = GlowDepth.additive(buffers).getBuffer(JetForgeRenderTypes.GLOW);
        pose.translate(0, 0.01, 0);
        FxDraw.ring(pose.last(), vc, r * 0.96F, r + 0.06F, WHITE, (int) (235 * k), (int) (190 * k));
        FxDraw.ring(pose.last(), vc, r + 0.06F, r + 0.55F, RIM, (int) (120 * k), 0);
        pose.popPose();
        for (int i = 0; i < 12; i++) {
            float phase = Mth.frac(age * 0.07F + i * 0.618F);
            if (!sinking) phase = 1 - phase;
            float ang = i * 2.399F, d = r * (1.5F - 0.8F * phase), h = 1.5F * (1 - phase);
            Vec3 from = new Vec3(Mth.cos(ang) * d, h + 0.25, Mth.sin(ang) * d), to = new Vec3(Mth.cos(ang) * d * 0.95, h, Mth.sin(ang) * d * 0.95);
            streak(pose.last(), vc, from, to, 0.014F, i % 3 == 0 ? WHITE : GOLD, (int) (120 * k * Mth.sin(Mth.PI * phase)));
        }
    }

    // ------------------------------------------------------------------ 合技「四重皆既」

    /** 仲間の i 番目の手の先（ワールドの座標）。 */
    private static Vec3 partnerHand(RuinAndroid p, float pt) {
        Vec3 f = Vec3.directionFromRotation(0, Mth.rotLerp(pt, p.yBodyRotO, p.yBodyRot));
        return p.getPosition(pt).add(f.x * 0.3 + f.z * 0.25, 1.75, f.z * 0.3 - f.x * 0.25);
    }

    /** 明るい空を背にしても色が残るように、白みを抜いた色。 */
    private static int vivid(int rgb) {
        int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255, low = Math.min(r, Math.min(g, b)) * 4 / 5;
        return r - low << 16 | g - low << 8 | b - low;
    }

    /** 呼びかけ: 仲間の手に、それぞれの色の光が灯る。 */
    private static void call(ScytheAndroid a, float pt, float t, PoseStack pose, MultiBufferSource buffers, Quaternionf camera) {
        VertexConsumer vc = GlowDepth.additive(buffers).getBuffer(JetForgeRenderTypes.GLOW);
        Vec3 base = a.getPosition(pt);
        float wave = Mth.frac(t / 16);
        pose.pushPose();
        pose.translate(0, 0.05, 0);
        FxDraw.ring(pose.last(), vc, 9 * wave, 9 * wave + 0.3F, RIM, 0, (int) (90 * Mth.sin(Mth.PI * wave)));
        pose.popPose();
        for (int i = 0; i < ScytheAndroid.PARTNERS; i++) {
            RuinAndroid p = a.partner(i);
            if (p == null || p.state() != RuinAndroid.STATE_ASSIST) continue;
            orb(pose, vc, camera, partnerHand(p, pt).subtract(base), 0.32F * ease(p.stateTime(pt) / 8), p.accent(), 220);
        }
    }

    private static void orb(PoseStack pose, VertexConsumer vc, Quaternionf camera, Vec3 at, float size, int rgb, int alpha) {
        if (size < 0.01F) return;
        pose.pushPose();
        pose.translate(at.x, at.y, at.z);
        FxDraw.billboard(pose, vc, camera, size, rgb, alpha);
        FxDraw.billboard(pose, vc, camera, size * 0.4F, WHITE, alpha);
        pose.popPose();
    }

    /** 仲間の光が流れ込み、頭上の黒い太陽が育つ。まわりを3色の輪がめぐる。pose の原点は黒い太陽。 */
    private static void grand(ScytheAndroid a, float pt, float t, float age, PoseStack pose, MultiBufferSource buffers, Quaternionf camera) {
        float left = ScytheAndroid.GRAND - t, open = ease(t / 14), grown = open * (0.6F + 0.4F * ease((t - 10) / 30));
        float shrink = 1 - 0.6F * ease((5 - left) / 5), r = 1.15F * grown * shrink * (1 + 0.025F * Mth.sin(age * 0.8F));
        VertexConsumer vc = GlowDepth.additive(buffers).getBuffer(JetForgeRenderTypes.GLOW);
        Vec3 core = a.core();
        for (int i = 0; i < ScytheAndroid.PARTNERS; i++) {
            RuinAndroid p = a.partner(i);
            if (p == null) continue;
            int rgb = vivid(p.accent());
            // 手から黒い太陽の縁へ、弧を描いて流れる光
            Vec3 hand = partnerHand(p, pt).subtract(core), last = hand, end = hand.add(0, 1.6, 0).normalize().scale(r * 1.02);
            orb(pose, vc, camera, hand, 0.4F, rgb, (int) (220 * shrink));
            int n = 14;
            for (int k = 1; k <= n; k++) {
                float u = k / (float) n * Math.min(1, t / 8);
                Vec3 at = hand.lerp(end, u).add(0, 1.1 * Mth.sin(Mth.PI * u) * (1 - 0.4 * u), 0);
                float flow = (0.55F + 0.45F * Mth.sin(k * 1.1F - age * 0.9F)) * (1 - 0.9F * u * u * u * u);     // 黒い太陽の縁で溶けて消える
                ribbon(pose.last(), vc, at, last, 0.05F + 0.05F * flow, 0.05F + 0.05F * flow, rgb, (int) (190 * flow * shrink), (int) (190 * flow * shrink));
                streak(pose.last(), vc, last, at, 0.018F, WHITE, (int) (60 * flow * shrink));
                last = at;
            }
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(i * 120 + age * 3));
            pose.mulPose(Axis.XP.rotationDegrees(58));
            pose.mulPose(Axis.YP.rotationDegrees(age * 7));
            float o = r * (1.75F + 0.2F * i);
            FxDraw.crescent(pose.last(), vc, 0, 250, o, 0.16F * grown, rgb, (int) (210 * open * shrink));
            FxDraw.crescent(pose.last(), vc, 20, 230, o, 0.05F * grown, WHITE, (int) (200 * open * shrink));
            pose.popPose();
        }
        float reach = (float) ScytheAndroid.GRAND_GATHER;
        for (int i = 0; i < 36; i++) {
            float phase = Mth.frac(age * 0.03F + i * 0.618F);
            streak(pose.last(), vc, stream(i, phase, r, reach), stream(i, phase + 0.06F, r, reach), 0.02F, i % 3 == 0 ? WHITE : GOLD,
                    (int) (105 * open * Mth.sin(Mth.PI * phase)));
        }
        eclipse(pose, buffers, camera, r, open, age, true);
    }

    /** 合技の一閃: 4体の色の刃が、黒い太陽で交わる。 */
    private static void grandCut(ScytheAndroid a, float t, PoseStack pose, MultiBufferSource buffers, Quaternionf camera) {
        if (t >= 18) return;
        VertexConsumer vc = GlowDepth.additive(buffers).getBuffer(JetForgeRenderTypes.GLOW);
        float k = 1 - ease(t / 18), u = 1 - (1 - Mth.clamp(t / 6, 0, 1)) * (1 - Mth.clamp(t / 6, 0, 1));
        for (int i = 0; i <= ScytheAndroid.PARTNERS; i++) {
            float at = t - i * 0.9F;                            // 1本ずつ、わずかにずれて走る
            if (at < 0) continue;
            RuinAndroid p = i < ScytheAndroid.PARTNERS ? a.partner(i) : a;
            int rgb = p == null || p == a ? RIM : vivid(p.accent());
            float f = 1 - ease(at / 12), len = 13 * (0.4F + 0.6F * ease(at / 2.5F)), ang = 20 + i * 45;
            FxDraw.flare(pose, vc, camera, len, 0.42F * f, ang, rgb, (int) (235 * f));
            FxDraw.flare(pose, vc, camera, len * 0.9F, 0.13F * f, ang, WHITE, (int) (255 * f));
        }
        float r = 0.5F + (float) ScytheAndroid.GRAND_RADIUS * u;
        FxDraw.ring(pose.last(), vc, Math.max(0, r - 1), r, RIM, 0, (int) (105 * k));
        FxDraw.ring(pose.last(), vc, r, r + 0.09F, WHITE, (int) (220 * k), 0);
        if (t < 9) FxDraw.billboard(pose, vc, camera, 3 * (1 - t / 9) + 0.3F, RIM, (int) (160 * (1 - t / 9)));
    }

    /** 今の位置のまま、向きと大きさの変形だけを外した pose（丸い光をカメラへ向けるため）。画面の中では、そのまま正面を向く。 */
    private static PoseStack faceCamera(PoseStack pose) {
        Vector3f at = pose.last().pose().getTranslation(new Vector3f());
        float scale = pose.last().pose().getScale(new Vector3f()).x;
        PoseStack out = new PoseStack();
        out.translate(at.x, at.y, at.z);
        if (!AndroidRenderer.inGui) out.mulPose(CameraCapture.facing());
        out.scale(scale, scale, scale);
        return out;
    }

    // ------------------------------------------------------------------ 光輪

    /** 頭の後ろに浮かぶ黒い輪と、日食の縁の光。輪の上を、ダイヤモンドリングの光の粒がゆっくりめぐる。 */
    private static void halo(AndroidModel m, PoseStack pose, MultiBufferSource buffers, int light, ScytheAndroid a, float glow, float age) {
        pose.pushPose();
        m.toHead(pose);
        pose.scale(1 / 16F, 1 / 16F, 1 / 16F);
        // つばの広い帽子の後ろの縁は、輪に触れない所まで離す
        float brim = switch (a.decorStyle(io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HEAD)) {
            case "straw_hat" -> 2.0F;
            case "witch_hat" -> 1.4F;
            case "space_helmet" -> 1.0F;
            default -> 0;
        };
        pose.translate(0, -5.2F + 0.18F * Mth.sin(age * 0.07F), 6.6F + brim);
        pose.mulPose(Axis.XP.rotationDegrees(-7));
        float r = 6.3F;
        int seg = 36;
        VertexConsumer body = buffers.getBuffer(net.minecraft.client.renderer.rendertype.RenderTypes.entityCutout(FxDraw.WHITE));
        for (int i = 0; i < seg; i++) {
            pose.pushPose();
            pose.mulPose(Axis.ZP.rotationDegrees(i * 360F / seg));
            float half = r * Mth.PI / seg + 0.05F;
            FxDraw.box(pose, body, -half, r - 0.5F, -0.3F, half, r + 0.5F, 0.3F, light, i % 9 == 0 ? BLADE_HI : BLADE);
            pose.popPose();
        }
        PoseStack.Pose p = pose.last();
        VertexConsumer shine = buffers.getBuffer(AndroidRenderer.Shine.TYPE);
        int rim = scale(RIM, Math.min(1, 0.35F + 0.65F * glow));
        for (float z : new float[] {-0.34F, 0.34F}) {
            band(p, shine, r + 0.42F, r + 0.72F, z, rim, 255, rim, 255);
            band(p, shine, r - 0.58F, r - 0.46F, z, scale(GOLD, 0.6F * Math.min(1, glow)), 255, scale(GOLD, 0.6F * Math.min(1, glow)), 255);
        }
        // 光の粒: 40秒で1周
        double turn = age * Math.PI / 400 + a.getId() * 1.7;
        float bx = (float) Math.sin(turn) * (r + 0.4F), by = (float) -Math.cos(turn) * (r + 0.4F);
        AndroidRenderer.glowBox(pose, shine, bx - 0.45F, by - 0.45F, -0.5F, bx + 0.45F, by + 0.45F, 0.5F, WHITE, 255);
        VertexConsumer light2 = AndroidWeaponLight.buffer(buffers, AndroidWeaponLight.Layer.GLOW);
        int alpha = (int) Math.min(200, 95 * glow);
        band(p, light2, r + 0.7F, r + 2.3F + 0.5F * glow, 0, RIM, alpha, RIM, 0);
        AndroidRenderer.glowBox(pose, light2, bx - 0.9F, by - 0.9F, -0.8F, bx + 0.9F, by + 0.9F, 0.8F, GOLD, (int) Math.min(200, 80 * glow));
        pose.popPose();
    }

    private static int scale(int rgb, float k) {
        return FxDraw.lerpRgb(0x100E14, rgb, Mth.clamp(k, 0, 1));
    }

    /** XY 平面の輪（両面）。 */
    private static void band(PoseStack.Pose p, VertexConsumer vc, float r0, float r1, float z, int rgb0, int a0, int rgb1, int a1) {
        int seg = 40;
        for (int i = 0; i < seg; i++) {
            float u = Mth.TWO_PI * i / seg, v = Mth.TWO_PI * (i + 1) / seg;
            float su = Mth.sin(u), cu = Mth.cos(u), sv = Mth.sin(v), cv = Mth.cos(v);
            quad(p, vc, su * r0, cu * r0, z, sv * r0, cv * r0, z, rgb0, a0, sv * r1, cv * r1, z, su * r1, cu * r1, z, rgb1, a1);
        }
    }

    /** 光の四角形（表裏の両方）。はじめの2点と、あとの2点で色を変える。 */
    private static void quad(PoseStack.Pose p, VertexConsumer vc, float x0, float y0, float z0, float x1, float y1, float z1, int rgbA, int alphaA,
                             float x2, float y2, float z2, float x3, float y3, float z3, int rgbB, int alphaB) {
        dot(p, vc, x0, y0, z0, rgbA, alphaA);
        dot(p, vc, x1, y1, z1, rgbA, alphaA);
        dot(p, vc, x2, y2, z2, rgbB, alphaB);
        dot(p, vc, x3, y3, z3, rgbB, alphaB);
        dot(p, vc, x3, y3, z3, rgbB, alphaB);
        dot(p, vc, x2, y2, z2, rgbB, alphaB);
        dot(p, vc, x1, y1, z1, rgbA, alphaA);
        dot(p, vc, x0, y0, z0, rgbA, alphaA);
    }

    private static void dot(PoseStack.Pose p, VertexConsumer vc, float x, float y, float z, int rgb, int alpha) {
        vc.addVertex(p, x, y, z).setColor(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, alpha);
    }

    // ------------------------------------------------------------------ 大鎌

    /** 刃の背（外側）の線。u は付け根 0 から刃先 1。 */
    private static float backX(float u) {
        return -0.06F + (BLADE_LENGTH + 0.06F) * u;
    }

    private static float backY(float u) {
        return TOP + 0.04F + 0.2F * Mth.sin(Mth.PI * 0.62F * u) - 0.5F * u * u;
    }

    /** 刃の幅（刃先へ細くなる）。 */
    private static float width(float u) {
        return 0.25F * (float) Math.pow(1 - u, 0.75) + 0.004F;
    }

    /** 出し入れの途中の刃の細り方。 */
    private static float slim(float blade) {
        return 0.3F + 0.7F * blade;
    }

    /** shaft は柄の長さの割合（手から両端へ伸びる）、blade は付け根から出ている刃の割合。どちらも 1 で出しきった姿。 */
    private static void scythe(PoseStack pose, MultiBufferSource buffers, int light, float glow, float shaft, float blade) {
        float top = TOP * shaft, butt = BUTT * shaft, drop = top - TOP, cap = Math.min(1, shaft * 2.5F), slim = slim(blade);
        VertexConsumer body = buffers.getBuffer(net.minecraft.client.renderer.rendertype.RenderTypes.entityCutout(FxDraw.WHITE));
        float r = 0.026F;
        FxDraw.box(pose, body, -r, butt, -r, r, top, r, light, POLE);                                              // 柄
        for (float y : new float[] {-0.42F, -0.1F}) {
            float from = Math.max(y, butt), to = Math.min(y + 0.2F, top);
            if (to > from) FxDraw.box(pose, body, -r - 0.007F, from, -r - 0.007F, r + 0.007F, to, r + 0.007F, light, WRAP);      // 両手の握りの革巻き
        }
        fitting(pose, body, light, 0.036F, butt - 0.05F * cap, butt + 0.02F * cap, cap, STEEL);                       // 石突き
        fitting(pose, body, light, 0.02F, butt - 0.12F * cap, butt - 0.05F * cap, cap, STEEL);
        fitting(pose, body, light, 0.05F, top - 0.2F * cap, top + 0.03F * cap, cap, BLADE_HI);                         // 刃を受ける金具
        fitting(pose, body, light, 0.056F, top - 0.23F * cap, top - 0.2F * cap, cap, STEEL);
        if (blade < 0.01F) return;
        // 刃: 背から刃先へ細くなる黒い三日月。背と両面を、暗い金属の板で張る
        PoseStack.Pose p = pose.last();
        int n = 16;
        float w = 0.016F, edge = 0.034F;
        for (int i = 0; i < n; i++) {
            float u0 = i / (float) n, u1 = (i + 1) / (float) n;
            float x0 = backX(u0 * blade), y0 = backY(u0 * blade) + drop, x1 = backX(u1 * blade), y1 = backY(u1 * blade) + drop;
            float w0 = width(u0) * slim, w1 = width(u1) * slim, i0 = y0 - w0, i1 = y1 - w1, m0 = y0 - 0.38F * w0, m1 = y1 - 0.38F * w1;
            for (int side = -1; side <= 1; side += 2) {
                float z = side * w;
                plate(p, body, light, BLADE_HI, side, x0, y0, z * 0.7F, x1, y1, z * 0.7F, x1, m1, z, x0, m0, z);
                plate(p, body, light, BLADE, side, x0, m0, z, x1, m1, z, x1, i1, z * 0.4F, x0, i0, z * 0.4F);
            }
            FxDraw.vertex(body, p, x0, y0, -w * 0.7F, BLADE_HI, 255, light, 0, 1, 0);
            FxDraw.vertex(body, p, x0, y0, w * 0.7F, BLADE_HI, 255, light, 0, 1, 0);
            FxDraw.vertex(body, p, x1, y1, w * 0.7F, BLADE_HI, 255, light, 0, 1, 0);
            FxDraw.vertex(body, p, x1, y1, -w * 0.7F, BLADE_HI, 255, light, 0, 1, 0);
        }
        // 背の側の短い鉤
        for (int side = -1; side <= 1; side += 2) {
            float hook = -0.04F - 0.2F * blade;
            plate(p, body, light, BLADE_HI, side, -0.04F, top + 0.02F, side * w, hook, top + 0.02F + 0.08F * blade, 0, hook, top + 0.01F + 0.08F * blade, 0, -0.04F, top - 0.12F, side * w);
        }
        // 刃先（内側の縁）の白い光: 細い芯と、外へ消える光
        VertexConsumer shine = buffers.getBuffer(AndroidRenderer.Shine.TYPE);
        int core = scale(RIM, 0.3F + 0.7F * glow);
        for (int i = 0; i < n; i++) {
            float u0 = i / (float) n, u1 = (i + 1) / (float) n;
            float x0 = backX(u0 * blade), x1 = backX(u1 * blade), i0 = backY(u0 * blade) + drop - width(u0) * slim, i1 = backY(u1 * blade) + drop - width(u1) * slim;
            float e0 = edge * (1 - 0.6F * u0), e1 = edge * (1 - 0.6F * u1);
            for (int side = -1; side <= 1; side += 2) {
                quad(p, shine, x0, i0 + e0 * 0.4F, side * w, x1, i1 + e1 * 0.4F, side * w, core, 255,
                        x1, i1 - e1 * 0.6F, 0, x0, i0 - e0 * 0.6F, 0, core, 255);
            }
        }
        VertexConsumer fx = AndroidWeaponLight.buffer(buffers, AndroidWeaponLight.Layer.GLOW);
        int alpha = (int) Math.min(210, 105 * glow);
        for (int i = 0; i < n; i++) {
            float u0 = i / (float) n, u1 = (i + 1) / (float) n;
            float x0 = backX(u0 * blade), x1 = backX(u1 * blade), i0 = backY(u0 * blade) + drop - width(u0) * slim - 0.02F, i1 = backY(u1 * blade) + drop - width(u1) * slim - 0.02F;
            float h = 0.11F + 0.04F * glow;
            quad(p, fx, x0, i0, 0, x1, i1, 0, RIM, alpha, x1, i1 - h * (1 - 0.5F * u1), 0, x0, i0 - h * (1 - 0.5F * u0), 0, GOLD, 0);
        }
    }

    /** 柄に付く四角い金具（half は太さの半分）。 */
    private static void fitting(PoseStack pose, VertexConsumer vc, int light, float half, float y0, float y1, float scale, int rgb) {
        half *= scale;
        FxDraw.box(pose, vc, -half, y0, -half, half, y1, half, light, rgb);
    }

    private static void plate(PoseStack.Pose p, VertexConsumer vc, int light, int rgb, int side, float x0, float y0, float z0, float x1, float y1, float z1,
                              float x2, float y2, float z2, float x3, float y3, float z3) {
        FxDraw.vertex(vc, p, x0, y0, z0, rgb, 255, light, 0, 0, side);
        FxDraw.vertex(vc, p, x1, y1, z1, rgb, 255, light, 0, 0, side);
        FxDraw.vertex(vc, p, x2, y2, z2, rgb, 255, light, 0, 0, side);
        FxDraw.vertex(vc, p, x3, y3, z3, rgb, 255, light, 0, 0, side);
    }

    // ------------------------------------------------------------------ 日食

    /**
     * 黒い球と、そのまわりの光冠。pose の原点が中心で、camera はカメラへ向ける回転。late なら雲のあとで描く（空を背にする大きなもの）。
     */
    private static void eclipse(PoseStack pose, MultiBufferSource buffers, Quaternionf camera, float r, float power, float age, boolean late) {
        FxDraw.sphere(pose.last(), buffers.getBuffer(net.minecraft.client.renderer.rendertype.RenderTypes.entitySolid(FxDraw.WHITE)), r, VOID, FxDraw.FULL_BRIGHT);
        VertexConsumer vc = late ? GlowDepth.additive(buffers).getBuffer(JetForgeRenderTypes.GLOW) : AndroidWeaponLight.buffer(buffers, AndroidWeaponLight.Layer.GLOW);
        pose.pushPose();
        pose.mulPose(camera);
        PoseStack.Pose p = pose.last();
        band(p, vc, r * 0.97F, r * 1.12F, 0, WHITE, (int) (255 * power), RIM, (int) (190 * power));
        band(p, vc, r * 1.12F, r * 1.6F, 0, RIM, (int) (170 * power), GOLD, (int) (60 * power));
        band(p, vc, r * 1.6F, r * 2.7F, 0, GOLD, (int) (60 * power), GOLD, 0);
        // 光冠の筋: 長さと向きの違う、先の細い光
        for (int i = 0; i < 9; i++) {
            float ang = i * 2.399F + age * 0.006F * (i % 2 == 0 ? 1 : -1), len = r * (2.2F + 1.1F * Mth.sin(i * 1.7F + age * 0.05F));
            float s = Mth.sin(ang), c = Mth.cos(ang), half = r * 0.13F;
            quad(p, vc, s * r - c * half, c * r + s * half, 0, s * r + c * half, c * r - s * half, 0, RIM, (int) (130 * power),
                    s * len, c * len, 0, s * len, c * len, 0, GOLD, 0);
        }
        // ダイヤモンドリング
        float bx = r * 1.03F * Mth.sin(0.8F), by = r * 1.03F * Mth.cos(0.8F);
        for (int i = 0; i < 12; i++) {
            float u = Mth.TWO_PI * i / 12, v = Mth.TWO_PI * (i + 1) / 12, d = r * 0.55F;
            quad(p, vc, bx, by, 0, bx, by, 0, WHITE, (int) (255 * power), bx + Mth.sin(v) * d, by + Mth.cos(v) * d, 0,
                    bx + Mth.sin(u) * d, by + Mth.cos(u) * d, 0, RIM, 0);
        }
        pose.popPose();
    }

    /** 技の光（pose の原点は体の足元。ワールドの向き）。 */
    static void renderFx(ScytheAndroid a, float pt, PoseStack pose, MultiBufferSource buffers, Quaternionf camera, int light) {
        if (a.isInvisible()) return;
        int s = a.state();
        float t = a.stateTime(pt), age = a.tickCount + pt;
        switch (s) {
            case ScytheAndroid.STATE_REAP -> trail(a, pt, t, 2.35F, 0.6F, 125, -95, -6, pose, buffers);
            case ScytheAndroid.STATE_RISE -> trail(a, pt, t - 3.6F, 2.3F, 0.6F, -110, 105, 26, pose, buffers);
            case ScytheAndroid.STATE_SHADOW_CUT -> trail(a, pt, t - ScytheAndroid.SHADOW_HIT + 2, 2.6F, 0.7F, 125, -95, 8, pose, buffers);
            case ScytheAndroid.STATE_TOTALITY_CUT, ScytheAndroid.STATE_GRAND_CUT -> trail(a, pt, t, 2.8F, 0.75F, 125, -95, -6, pose, buffers);
            case ScytheAndroid.STATE_RINGS -> flyingRings(a, pt, t, pose, buffers, light);
            case ScytheAndroid.STATE_GRAND_CALL -> call(a, pt, t, pose, buffers, camera);
            default -> {}
        }
        if (s == ScytheAndroid.STATE_SHADOW || s == ScytheAndroid.STATE_SHADOW_CUT) shadowDisc(a, t, age, pose, buffers);
        if (s == ScytheAndroid.STATE_HOOK) {
            hook(a, pt, t, pose, buffers);
        } else if (s == ScytheAndroid.STATE_TOTALITY || s == ScytheAndroid.STATE_TOTALITY_CUT || s == ScytheAndroid.STATE_GRAND || s == ScytheAndroid.STATE_GRAND_CUT) {
            Vec3 core = a.core();
            if (core.distanceToSqr(a.position()) > (s >= ScytheAndroid.STATE_GRAND ? 1000 : 100)) return;          // 位置がまだ届いていない
            Vec3 at = core.subtract(a.getPosition(pt));
            pose.pushPose();
            pose.translate(at.x, at.y, at.z);
            if (s == ScytheAndroid.STATE_TOTALITY) totality(a, t, age, pose, buffers, camera);
            else if (s == ScytheAndroid.STATE_GRAND) grand(a, pt, t, age, pose, buffers, camera);
            else if (s == ScytheAndroid.STATE_GRAND_CUT) grandCut(a, t, pose, buffers, camera);
            else flash(a, pt, t, pose, buffers, camera);
            pose.popPose();
        }
    }

    /** 刃の軌跡: 刃先の通った弧（start から end へ。度）に、内側の縁が白く明るい三日月を残す。roll は弧の傾き。 */
    private static void trail(ScytheAndroid a, float pt, float t, float radius, float width, float start, float end, float roll,
                              PoseStack pose, MultiBufferSource buffers) {
        if (t < 0) return;
        float u = 1 - (1 - Mth.clamp(t / 3, 0, 1)) * (1 - Mth.clamp(t / 3, 0, 1)), fade = 1 - ease((t - 2.5F) / 4.5F);
        if (fade <= 0) return;
        float head = Mth.lerp(u, start, end), tail = end < start ? Math.min(start, head + 165) : Math.max(start, head - 165);
        VertexConsumer vc = GlowDepth.additive(buffers).getBuffer(JetForgeRenderTypes.GLOW);
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(180 - Mth.rotLerp(pt, a.yBodyRotO, a.yBodyRot)));
        pose.translate(0, 0.95, 0);
        pose.mulPose(Axis.ZP.rotationDegrees(roll));
        FxDraw.crescent(pose.last(), vc, head, tail, radius, width, RIM, (int) (62 * fade));
        FxDraw.crescent(pose.last(), vc, head, tail, radius - width * 0.2F, width * 0.11F, WHITE, (int) (215 * fade));
        pose.popPose();
    }

    /** 引き寄せ: 前の広い扇の弧が、外から目の前へ縮んでくる。 */
    private static void hook(ScytheAndroid a, float pt, float t, PoseStack pose, MultiBufferSource buffers) {
        VertexConsumer vc = GlowDepth.additive(buffers).getBuffer(JetForgeRenderTypes.GLOW);
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(180 - Mth.rotLerp(pt, a.yBodyRotO, a.yBodyRot)));
        pose.translate(0, 0.35, 0);
        for (int i = 0; i < 4; i++) {
            float u = (t - 3 - i * 1.8F) / 7;
            if (u <= 0 || u >= 1) continue;
            float r = Mth.lerp(ease(u), (float) a.hookRadius(), (float) ScytheAndroid.GATHER_FRONT);
            int alpha = (int) (170 * Mth.sin(Mth.PI * u));
            FxDraw.crescent(pose.last(), vc, -75, 75, r, 0.7F, RIM, alpha);
            FxDraw.crescent(pose.last(), vc, -72, 72, r - 0.08F, 0.12F, WHITE, alpha);
            pose.translate(0, 0.22, 0);
        }
        pose.popPose();
    }

    /** 皆既: 黒い太陽と、中心へ巻き込まれる光の筋。床には届く範囲の薄い輪。 */
    private static void totality(ScytheAndroid a, float t, float age, PoseStack pose, MultiBufferSource buffers, Quaternionf camera) {
        float open = ease(t / ScytheAndroid.TOTALITY_OPEN), left = a.totalityTicks() - t;
        // 閉じる直前に一度しぼんで、強く光る
        float shrink = 1 - 0.55F * ease((6 - left) / 6), power = open * (0.85F + 0.35F * ease((8 - left) / 8));
        float r = 0.46F * open * shrink * (1 + 0.03F * Mth.sin(age * 0.7F));
        VertexConsumer vc = GlowDepth.additive(buffers).getBuffer(JetForgeRenderTypes.GLOW);
        float reach = (float) a.gatherRadius();
        for (int i = 0; i < 26; i++) {
            float phase = Mth.frac(age * 0.034F + i * 0.618F);
            Vec3 from = stream(i, phase, r, reach), to = stream(i, phase + 0.06F, r, reach);
            int alpha = (int) (95 * open * Mth.sin(Mth.PI * Math.min(1, phase * 1.02F)));
            streak(pose.last(), vc, from, to, 0.016F, i % 3 == 0 ? WHITE : GOLD, alpha);
        }
        pose.pushPose();
        pose.translate(0, -ScytheAndroid.CORE_HEIGHT + 0.06, 0);
        float pulse = 1 - Mth.frac(t / 14F);
        FxDraw.ring(pose.last(), vc, reach - 0.12F, reach, RIM, (int) (60 * open), 0);
        FxDraw.ring(pose.last(), vc, reach * pulse, reach * pulse + 0.35F, RIM, 0, (int) (80 * open * Mth.sin(Mth.PI * pulse)));
        pose.popPose();
        eclipse(pose, buffers, camera, r, Math.min(1, power), age, true);
    }

    /** 尾が細く消えていく光の筋（十字に組んだ2枚）。 */
    private static void streak(PoseStack.Pose p, VertexConsumer vc, Vec3 tail, Vec3 head, float half, int rgb, int alpha) {
        ribbon(p, vc, head, tail, half, 0, rgb, alpha, 0);
    }

    /** 太さと明るさの変わる光の帯（十字に組んだ2枚）。 */
    private static void ribbon(PoseStack.Pose p, VertexConsumer vc, Vec3 head, Vec3 tail, float half, float halfTail, int rgb, int alpha, int alphaTail) {
        Vec3 dir = head.subtract(tail);
        if (dir.lengthSqr() < 1e-6 || alpha <= 0 && alphaTail <= 0) return;
        float w = halfTail / Math.max(1e-4F, half);
        Vec3 side = dir.cross(new Vec3(0, 1, 0));
        side = side.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : side.normalize();
        Vec3 up = dir.cross(side).normalize();
        for (Vec3 way : new Vec3[] {side, up}) {
            float x = (float) way.x * half, y = (float) way.y * half, z = (float) way.z * half;
            float hx = (float) head.x, hy = (float) head.y, hz = (float) head.z, tx = (float) tail.x, ty = (float) tail.y, tz = (float) tail.z;
            quad(p, vc, hx - x, hy - y, hz - z, hx + x, hy + y, hz + z, rgb, Math.max(0, alpha),
                    tx + x * w, ty + y * w, tz + z * w, tx - x * w, ty - y * w, tz - z * w, rgb, Math.max(0, alphaTail));
        }
    }

    /** 中心へ巻き込まれる光の筋の位置（phase 0 で外、1 で黒い太陽の縁 inner）。 */
    private static Vec3 stream(int i, float phase, float inner, float reach) {
        float k = Math.max(0, 1 - phase), r = inner + (reach * (0.55F + 0.4F * Mth.frac(i * 0.37F)) - inner) * k * (float) Math.sqrt(k);
        float ang = i * 2.399F + 3.4F * phase * phase;
        return new Vec3(Mth.cos(ang) * r, (Mth.frac(i * 0.73F) - 0.35F) * 2.2F * k, Mth.sin(ang) * r);
    }

    /** 皆既の一閃: 黒い太陽がつぶれ、水平の光が走り抜ける。 */
    private static void flash(ScytheAndroid a, float pt, float t, PoseStack pose, MultiBufferSource buffers, Quaternionf camera) {
        if (t >= 11) return;
        float k = 1 - ease(t / 11);
        VertexConsumer vc = GlowDepth.additive(buffers).getBuffer(JetForgeRenderTypes.GLOW);
        float u = 1 - (1 - Mth.clamp(t / 5, 0, 1)) * (1 - Mth.clamp(t / 5, 0, 1));
        float r = 0.4F + (float) ScytheAndroid.CUT_RADIUS * u;
        FxDraw.ring(pose.last(), vc, Math.max(0, r - 0.6F), r, RIM, 0, (int) (110 * k));
        FxDraw.ring(pose.last(), vc, r, r + 0.07F, WHITE, (int) (220 * k), 0);
        if (t < 7) {
            float f = 1 - t / 7;
            FxDraw.flare(pose, vc, camera, 9 * (0.6F + 0.4F * u), 0.5F * f, 0, WHITE, (int) (255 * f));
            FxDraw.billboard(pose, vc, camera, 2.2F * f + 0.3F, RIM, (int) (150 * f));
        }
    }
}
