package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.genichimaruo.singulo.android.MedicAndroid;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

/**
 * 支援型「メリス」の装備と光の描画（0.26.0）。
 *
 * <ul>
 * <li>救護の背嚢: バックパック（内蔵）の背に白い板とミントに光る十字。左右に修理ドローンの巣があり、巣にいるドローンはそこに留まる。</li>
 * <li>癒しの立方体: 右の前腕の腕輪から出た留め具の先に浮かぶ、淡い黄緑に光る半透明の立方体。各面は明るい縁の帯と淡い面に分けて
 *     描き、中で緑の立体の十字がゆっくり回る。技の仕草の間は少し強く光り、十字も速く回る。部品どうしは重ねない（同じ面に2枚の面を
 *     置かない・面を突き抜けない）。光の層は深度を書いて面ごとに並べ替えるので、重なるとちらつく。十字は CORE の層で先に描き、立方体の
 *     面（GLOW の層）が手前で十字を隠さないようにする。</li>
 * <li>修理ドローン（世界の座標）: 白い小さな機体にミントの芯と4つの回転翼の光。巣から弧を描いて仲間の頭の上へ飛び、回りながら
 *     直すたびに下へ光を落とし、巣へ戻る。</li>
 * <li>障壁・鼓舞・修理の光（「六角の障壁」。{@link SupportFx}）: 障壁は六角の網のように並んだ光の板の殻、鼓舞は足もとから広がる
 *     光の壁、修理は相手の前に浮かぶ立体の十字と散る光の欠片。照射の光の筋は障壁だけ。</li>
 * </ul>
 */
final class MedicGear {
    private static final int WHITE = 0xE8ECF2, LIGHT = 0xCFD6E0, DARK = 0x3A4050;
    /** 立方体（淡い黄緑）、その稜線、中の十字（緑）、障壁の照射の白。 */
    private static final int CUBE = 0xC8FF7A, CUBE_EDGE = 0xEAFFB8, CROSS = 0x38F070, SHIELD = 0xE8FFF4;
    /** 立方体の中心と半分の大きさ、縁の帯の幅（前腕の座標、1/16 ブロック）。留め具の先（z = -2.3）から 0.2 離して浮かべる。 */
    private static final float HALF = 1.6F, CX = 0, CY = 3.4F, CZ = -2.5F - HALF, RIM = 0.22F;
    /** 中の十字の腕の長さと太さ（回しても縁の帯の内側に収まる: √(ARM² + W²) < HALF - RIM）。 */
    private static final float ARM = 1.15F, W = 0.36F;

    private MedicGear() {}

    static void renderGear(AndroidRenderer renderer, AndroidModel m, PoseStack pose, MultiBufferSource buffers, int light, MedicAndroid medic, float partialTick, float age) {
        int s = medic.state();
        boolean busy = medic.beamFlash() > 0 || s == MedicAndroid.STATE_REPAIR || s == MedicAndroid.STATE_BARRIER || s == MedicAndroid.STATE_RALLY;
        float pulse = 0.7F + 0.3F * Mth.sin(age * (busy ? 0.6F : 0.15F));
        int a = (int) ((busy ? 230 : 150) * pulse);

        // 救護の背嚢: 背の白い板と十字、左右のドローンの巣
        if (m.backpack.visible) {
            pose.pushPose();
            m.toBackpack(pose);
            pose.scale(1 / 16F, 1 / 16F, 1 / 16F);
            VertexConsumer body = buffers.getBuffer(RenderType.entityCutoutNoCull(FxDraw.WHITE));
            FxDraw.box(pose, body, -2.2F, -6.2F, 3.0F, 2.2F, -1.8F, 3.2F, light, WHITE);
            for (int i = 0; i < MedicAndroid.DRONES; i++) {
                float x = i == 0 ? -3.2F : 3.2F;
                FxDraw.box(pose, body, x - 0.9F, -6.0F, 1.2F, x + 0.9F, -4.6F, 3.06F, light, LIGHT);          // 巣の受け皿
                if (medic.dronePhase(i) == MedicAndroid.DRONE_DOCKED) {
                    FxDraw.box(pose, body, x - 0.8F, -4.6F, 1.3F, x + 0.8F, -3.9F, 2.9F, light, WHITE);     // 留まっているドローン
                }
            }
            // 光は、固い形をすべて描いてから（画面の姿の枠では、光の描き込み先を求めた時点で body が閉じて落ちる）
            VertexConsumer fx = AndroidWeaponLight.lightning(buffers, AndroidWeaponLight.Layer.GLOW);
            AndroidRenderer.glowBox(pose, fx, -0.45F, -5.5F, 3.2F, 0.45F, -2.5F, 3.32F, MedicAndroid.ACCENT, a);
            AndroidRenderer.glowBox(pose, fx, -1.5F, -4.45F, 3.2F, 1.5F, -3.55F, 3.32F, MedicAndroid.ACCENT, a);
            for (int i = 0; i < MedicAndroid.DRONES; i++) {
                float x = i == 0 ? -3.2F : 3.2F;
                if (medic.dronePhase(i) == MedicAndroid.DRONE_DOCKED) {
                    AndroidRenderer.glowBox(pose, fx, x - 0.35F, -3.95F, 1.75F, x + 0.35F, -3.75F, 2.45F, MedicAndroid.ACCENT, a);
                }
            }
            pose.popPose();
        }

        // 右手の癒しの立方体（前腕に留め具で着ける）
        pose.pushPose();
        m.toRightForearm(pose);
        pose.scale(1 / 16F, 1 / 16F, 1 / 16F);
        VertexConsumer body = buffers.getBuffer(RenderType.entityCutoutNoCull(FxDraw.WHITE));
        FxDraw.box(pose, body, -1.85F, 2.4F, -1.85F, 1.85F, 4.3F, 1.85F, light, WHITE);               // 腕輪
        FxDraw.box(pose, body, -1.95F, 3.1F, -1.95F, 1.95F, 3.6F, 1.95F, light, DARK);                // 継ぎ目の帯
        FxDraw.box(pose, body, -0.6F, 2.9F, -2.3F, 0.6F, 3.9F, -1.8F, light, LIGHT);                  // 留め具（腕輪の中から）
        // 障壁の光は、掲げた前腕と同じ変換を使って立方体の中心から照射する。
        if (medic.beamFlash() > 0) renderer.rememberMuzzle(pose, medic, CX, CY, CZ);
        cube(pose, buffers, age, busy, pulse);
        pose.popPose();
    }

    /** 光る半透明の立方体と、中で回る緑の立体の十字。 */
    private static void cube(PoseStack pose, MultiBufferSource buffers, float age, boolean busy, float pulse) {
        VertexConsumer glow = AndroidWeaponLight.lightning(buffers, AndroidWeaponLight.Layer.GLOW);
        VertexConsumer core = AndroidWeaponLight.lightning(buffers, AndroidWeaponLight.Layer.CORE);
        float soft = 0.9F + 0.1F * pulse;
        int face = (int) ((busy ? 44 : 26) * soft), rim = (int) ((busy ? 150 : 96) * soft);
        float[] lo = {CX - HALF, CY - HALF, CZ - HALF}, hi = {CX + HALF, CY + HALF, CZ + HALF};
        PoseStack.Pose p = pose.last();
        for (int axis = 0; axis < 3; axis++) {
            int u = (axis + 1) % 3, v = (axis + 2) % 3;
            for (float at : new float[]{lo[axis], hi[axis]}) {
                framedFace(p, glow, axis, at, lo[u], hi[u], lo[v], hi[v], RIM, face, rim);
            }
        }
        // 立体の十字（plus の形の板に厚みをつけた1つの形）をゆっくり回す
        pose.pushPose();
        pose.translate(CX, CY, CZ);
        pose.mulPose(Axis.YP.rotationDegrees(age * (busy ? 9F : 3.5F)));
        pose.mulPose(Axis.XP.rotationDegrees(12 * Mth.sin(age * 0.05F)));
        int c = (int) ((busy ? 200 : 150) * soft);
        cross(pose.last(), core, ARM, W, c);
        pose.popPose();
    }

    /**
     * 立方体の1つの面（axis の座標が at）。縁の4本の帯（明るい）と内側の面（淡い）に分けて、同じ面の上で重ならないように並べる。
     * u, v は面の中の2つの軸の範囲。
     */
    private static void framedFace(PoseStack.Pose p, VertexConsumer vc, int axis, float at, float u0, float u1, float v0, float v1,
                                   float e, int faceAlpha, int rimAlpha) {
        rect(p, vc, axis, at, u0, u1, v0, v0 + e, CUBE_EDGE, rimAlpha);
        rect(p, vc, axis, at, u0, u1, v1 - e, v1, CUBE_EDGE, rimAlpha);
        rect(p, vc, axis, at, u0, u0 + e, v0 + e, v1 - e, CUBE_EDGE, rimAlpha);
        rect(p, vc, axis, at, u1 - e, u1, v0 + e, v1 - e, CUBE_EDGE, rimAlpha);
        rect(p, vc, axis, at, u0 + e, u1 - e, v0 + e, v1 - e, CUBE, faceAlpha);
    }

    /** 十字: 前後の面は中心と4本の腕の5つの四角、腕は先と両脇の面。内側の面は描かない（どの面も重ならない）。中心は白く。 */
    private static void cross(PoseStack.Pose p, VertexConsumer vc, float arm, float w, int alpha) {
        for (float z : new float[]{-w, w}) {
            rect(p, vc, 2, z, -w, w, -w, w, 0xE8FFE8, alpha);
            rect(p, vc, 2, z, w, arm, -w, w, CROSS, alpha);
            rect(p, vc, 2, z, -arm, -w, -w, w, CROSS, alpha);
            rect(p, vc, 2, z, -w, w, w, arm, CROSS, alpha);
            rect(p, vc, 2, z, -w, w, -arm, -w, CROSS, alpha);
        }
        int side = alpha * 3 / 4;
        for (float s : new float[]{-1, 1}) {
            // 横の腕（x）: 先の面、上と下の面
            rect(p, vc, 0, s * arm, -w, w, -w, w, CROSS, side);
            rect(p, vc, 1, w, -w, w, Math.min(s * w, s * arm), Math.max(s * w, s * arm), CROSS, side);
            rect(p, vc, 1, -w, -w, w, Math.min(s * w, s * arm), Math.max(s * w, s * arm), CROSS, side);
            // 縦の腕（y）: 先の面、左右の面
            rect(p, vc, 1, s * arm, -w, w, -w, w, CROSS, side);
            rect(p, vc, 0, w, Math.min(s * w, s * arm), Math.max(s * w, s * arm), -w, w, CROSS, side);
            rect(p, vc, 0, -w, Math.min(s * w, s * arm), Math.max(s * w, s * arm), -w, w, CROSS, side);
        }
    }

    /**
     * 軸 axis（0 = x, 1 = y, 2 = z）に垂直な、座標 at の四角（両面）。面の中の軸は (axis + 1) % 3 が u、(axis + 2) % 3 が v。
     */
    private static void rect(PoseStack.Pose p, VertexConsumer vc, int axis, float at, float u0, float u1, float v0, float v1, int rgb, int alpha) {
        float[][] q = {{u0, v0}, {u1, v0}, {u1, v1}, {u0, v1}};
        int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
        float[] xyz = new float[3];
        for (int pass = 0; pass < 2; pass++) {
            for (int k = 0; k < 4; k++) {
                float[] uv = q[pass == 0 ? k : 3 - k];
                xyz[axis] = at;
                xyz[(axis + 1) % 3] = uv[0];
                xyz[(axis + 2) % 3] = uv[1];
                vc.vertex(p.pose(), xyz[0], xyz[1], xyz[2]).color(r, g, b, alpha).endVertex();
            }
        }
    }

    /** 障壁の光の筋と光の殻、修理ドローン、鼓舞の輪（pose は描いている個体の位置が原点）。 */
    static void renderFx(AndroidRenderer renderer, MedicAndroid medic, float partialTick, PoseStack pose, MultiBufferSource buffers, Quaternionf camera, int light) {
        Vec3 origin = medic.getPosition(partialTick);
        long now = medic.level().getGameTime();
        double time = now + (double) partialTick;
        Entity target = medic.beamTarget();
        int flash = medic.beamFlash();
        if (target != null && flash > 0 && medic.beamKind() == MedicAndroid.BEAM_BARRIER) {
            float k = Mth.clamp((flash - partialTick) / MedicAndroid.FLASH, 0, 1);
            Vec3 from = renderer.muzzle(medic, medic.emitter().subtract(medic.position()));
            Vec3 to = target.getPosition(partialTick).add(0, target.getBbHeight() * 0.55, 0).subtract(origin);
            FxDraw.beam(pose.last(), AndroidWeaponLight.buffer(buffers, AndroidWeaponLight.Layer.CORE), from, to, 0.02F + 0.02F * k, 0xFFFFFF, (int) (200 * k));
            FxDraw.beam(pose.last(), AndroidWeaponLight.buffer(buffers, AndroidWeaponLight.Layer.GLOW), from, to, 0.05F + 0.07F * k, SHIELD, (int) (160 * k));
        }
        // 障壁: 六角の網のような光の板の殻（SupportFx）
        Entity shielded = medic.barrierTarget();
        int left = medic.barrierLeft();
        if (shielded != null && left > 0) {
            Vec3 c = shielded.getPosition(partialTick).add(0, shielded.getBbHeight() * 0.5, 0).subtract(origin);
            pose.pushPose();
            pose.translate(c.x, c.y, c.z);
            SupportFx.barrier(pose, buffers, shielded.getBbHeight(), shielded.getBbWidth(), time,
                    MedicAndroid.BARRIER_TICKS - left + partialTick, Mth.clamp((left - partialTick) / 20F, 0, 1), shielded.getId());
            pose.popPose();
        }
        // 鼓舞: 足もとから広がる光の壁
        float since = now - medic.rallyAt() + partialTick;
        if (medic.rallyAt() >= 0 && since >= 0 && since < SupportFx.RALLY_LIFE) {
            pose.pushPose();
            pose.translate(0, 0.06, 0);
            SupportFx.rally(pose, buffers, since);
            pose.popPose();
        }
        VertexConsumer glow = GlowDepth.of(buffers, FxDraw.WHITE);
        // 修理ドローン
        VertexConsumer body = buffers.getBuffer(RenderType.entityCutoutNoCull(FxDraw.WHITE));
        for (int i = 0; i < MedicAndroid.DRONES; i++) {
            int phase = medic.dronePhase(i);
            if (phase == MedicAndroid.DRONE_DOCKED) continue;
            Entity t = medic.droneTarget(i);
            Vec3 dock = medic.dock(i, partialTick);
            Vec3 hover = t == null ? dock : MedicAndroid.hover(t, i, time, partialTick);
            float elapsed = now - medic.droneStart(i) + partialTick;
            float flight = Math.max(1, medic.droneFlight(i));
            Vec3 p;
            if (phase == MedicAndroid.DRONE_WORKING) {
                p = hover;
            } else {
                float k = Mth.clamp(elapsed / flight, 0, 1);
                k = k * k * (3 - 2 * k);
                Vec3 a = phase == MedicAndroid.DRONE_OUT ? dock : hover, b = phase == MedicAndroid.DRONE_OUT ? hover : dock;
                p = a.lerp(b, k).add(0, Mth.sin(k * Mth.PI) * 0.7, 0);
            }
            Vec3 at = p.subtract(origin);
            drone(pose, body, glow, camera, at, time + i * 7, light);
            // 直すたびに、相手へ光を落とす
            if (phase == MedicAndroid.DRONE_WORKING && t != null && elapsed >= MedicAndroid.DRONE_FIRST_PULSE) {
                float since2 = (elapsed - MedicAndroid.DRONE_FIRST_PULSE) % MedicAndroid.DRONE_PULSE;
                if (since2 < SupportFx.HEAL_LIFE) {
                    Vec3 to = t.getPosition(partialTick).add(0, t.getBbHeight() * 0.55, 0).subtract(origin);
                    // 修理光の回転は毎 tick 6 度と 11 度。360 tick で両方とも元に戻る。
                    SupportFx.heal(pose, buffers, at, to, since2, now % 360 + partialTick,
                            (long) ((elapsed - MedicAndroid.DRONE_FIRST_PULSE) / MedicAndroid.DRONE_PULSE) * 97 + i);
                    body = buffers.getBuffer(RenderType.entityCutoutNoCull(FxDraw.WHITE));
                    glow = GlowDepth.of(buffers, FxDraw.WHITE);
                }
            }
        }
    }

    /** 小さな修理ドローン: 白い機体、ミントの芯、4つの回転翼の光。 */
    private static void drone(PoseStack pose, VertexConsumer body, VertexConsumer glow, Quaternionf camera, Vec3 at, double time, int light) {
        double y = at.y + 0.05 * Math.sin(time * 0.4);
        pose.pushPose();
        pose.translate(at.x, y, at.z);
        pose.mulPose(Axis.YP.rotationDegrees((float) (time * 4 % 360)));
        FxDraw.box(pose, body, -0.08F, -0.03F, -0.08F, 0.08F, 0.04F, 0.08F, light, WHITE);
        FxDraw.box(pose, body, -0.03F, -0.06F, -0.03F, 0.03F, -0.03F, 0.03F, light, DARK);
        for (int k = 0; k < 4; k++) {
            float ang = Mth.HALF_PI * k + Mth.PI / 4;
            float x = Mth.cos(ang) * 0.13F, z = Mth.sin(ang) * 0.13F;
            FxDraw.box(pose, body, Math.min(0, x) - 0.01F, 0.0F, Math.min(0, z) - 0.01F, Math.max(0, x) + 0.01F, 0.02F, Math.max(0, z) + 0.01F,
                    light, LIGHT);
            pose.pushPose();
            pose.translate(x, 0.035F, z);
            FxDraw.ring(pose.last(), glow, 0.0F, 0.06F, MedicAndroid.ACCENT, 70, 10);
            pose.popPose();
        }
        pose.popPose();
        pose.pushPose();
        pose.translate(at.x, y, at.z);
        FxDraw.billboard(pose, glow, camera, 0.14F, MedicAndroid.ACCENT, 200);
        pose.popPose();
    }
}
