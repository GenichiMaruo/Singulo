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
 * <li>癒しの立方体: 右の前腕の前に留め具で着けた、淡い黄緑に光る半透明の立方体（光る稜線つき）。中で緑の立体の十字がゆっくり回る。
 *     技の仕草の間は強く光り、十字も速く回る。</li>
 * <li>修理ドローン（世界の座標）: 白い小さな機体にミントの芯と4つの回転翼の光。巣から弧を描いて仲間の頭の上へ飛び、回りながら
 *     直すたびに下へ光を落とし、巣へ戻る。</li>
 * <li>鼓舞: 足もとから広がる若葉色の光の輪。障壁: 張った相手のまわりの淡い光の殻と、3本の回る光の輪。照射の光の筋は障壁だけ。</li>
 * </ul>
 */
final class MedicGear {
    private static final int WHITE = 0xE8ECF2, LIGHT = 0xCFD6E0, DARK = 0x3A4050;
    /** 立方体（淡い黄緑）、その稜線、中の十字（緑）、障壁の白、鼓舞の若葉色。 */
    private static final int CUBE = 0xC8FF7A, CUBE_EDGE = 0xEAFFB8, CROSS = 0x38F070, SHIELD = 0xE8FFF4, RALLY = 0xB4FF6A;
    /** 立方体の中心と半分の大きさ（前腕の座標、1/16 ブロック）。 */
    private static final float CX = 0, CY = 3.4F, CZ = -3.9F, HALF = 1.9F;

    private MedicGear() {}

    static void renderGear(AndroidModel m, PoseStack pose, MultiBufferSource buffers, int light, MedicAndroid medic, float partialTick, float age) {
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
            VertexConsumer fx = AndroidWeaponLight.lightning(buffers, AndroidWeaponLight.Layer.GLOW);
            AndroidRenderer.glowBox(pose, fx, -0.45F, -5.5F, 3.2F, 0.45F, -2.5F, 3.32F, MedicAndroid.ACCENT, a);
            AndroidRenderer.glowBox(pose, fx, -1.5F, -4.45F, 3.2F, 1.5F, -3.55F, 3.32F, MedicAndroid.ACCENT, a);
            for (int i = 0; i < MedicAndroid.DRONES; i++) {
                float x = i == 0 ? -3.2F : 3.2F;
                FxDraw.box(pose, body, x - 0.9F, -6.0F, 1.2F, x + 0.9F, -4.6F, 3.0F, light, LIGHT);          // 巣の受け皿
                if (medic.dronePhase(i) == MedicAndroid.DRONE_DOCKED) {
                    FxDraw.box(pose, body, x - 0.8F, -4.6F, 1.3F, x + 0.8F, -3.9F, 2.9F, light, WHITE);     // 留まっているドローン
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
        FxDraw.box(pose, body, -0.6F, 2.9F, -2.15F, 0.6F, 3.9F, -1.85F, light, LIGHT);                // 留め具
        cube(pose, buffers, age, busy, pulse);
        pose.popPose();
    }

    /** 光る半透明の立方体と、中で回る緑の立体の十字。 */
    private static void cube(PoseStack pose, MultiBufferSource buffers, float age, boolean busy, float pulse) {
        VertexConsumer glow = AndroidWeaponLight.lightning(buffers, AndroidWeaponLight.Layer.GLOW);
        VertexConsumer core = AndroidWeaponLight.lightning(buffers, AndroidWeaponLight.Layer.CORE);
        float x0 = CX - HALF, x1 = CX + HALF, y0 = CY - HALF, y1 = CY + HALF, z0 = CZ - HALF, z1 = CZ + HALF;
        int face = (int) ((busy ? 70 : 46) * pulse);
        AndroidRenderer.glowBox(pose, glow, x0, y0, z0, x1, y1, z1, CUBE, face);
        // 12本の稜線
        float e = 0.2F;
        int edge = (int) ((busy ? 220 : 160) * (0.85F + 0.15F * pulse));
        for (float y : new float[]{y0, y1}) {
            for (float z : new float[]{z0, z1}) AndroidRenderer.glowBox(pose, glow, x0, y - e, z - e, x1, y + e, z + e, CUBE_EDGE, edge);
            for (float x : new float[]{x0, x1}) AndroidRenderer.glowBox(pose, glow, x - e, y - e, z0, x + e, y + e, z1, CUBE_EDGE, edge);
        }
        for (float x : new float[]{x0, x1}) {
            for (float z : new float[]{z0, z1}) AndroidRenderer.glowBox(pose, glow, x - e, y0, z - e, x + e, y1, z + e, CUBE_EDGE, edge);
        }
        // 立体の十字（縦と横の棒。奥行きもある）をゆっくり回す
        pose.pushPose();
        pose.translate(CX, CY, CZ);
        pose.mulPose(Axis.YP.rotationDegrees(age * (busy ? 9F : 3.5F)));
        pose.mulPose(Axis.XP.rotationDegrees(12 * Mth.sin(age * 0.05F)));
        float arm = 1.25F, w = 0.42F;
        int c = (int) ((busy ? 235 : 190) * (0.85F + 0.15F * pulse));
        AndroidRenderer.glowBox(pose, glow, -arm, -w, -w, arm, w, w, CROSS, c);
        AndroidRenderer.glowBox(pose, glow, -w, -arm, -w, w, arm, w, CROSS, c);
        AndroidRenderer.glowBox(pose, core, -w * 0.5F, -w * 0.5F, -w * 0.5F, w * 0.5F, w * 0.5F, w * 0.5F, 0xF0FFF0, c);
        pose.popPose();
    }

    /** 障壁の光の筋と光の殻、修理ドローン、鼓舞の輪（pose は描いている個体の位置が原点）。 */
    static void renderFx(MedicAndroid medic, float partialTick, PoseStack pose, MultiBufferSource buffers, Quaternionf camera, int light) {
        Vec3 origin = medic.getPosition(partialTick);
        float time = medic.level().getGameTime() + partialTick;
        Entity target = medic.beamTarget();
        int flash = medic.beamFlash();
        if (target != null && flash > 0 && medic.beamKind() == MedicAndroid.BEAM_BARRIER) {
            float k = Mth.clamp((flash - partialTick) / MedicAndroid.FLASH, 0, 1);
            Vec3 from = medic.emitter().subtract(medic.position());
            Vec3 to = target.getPosition(partialTick).add(0, target.getBbHeight() * 0.55, 0).subtract(origin);
            FxDraw.beam(pose.last(), AndroidWeaponLight.buffer(buffers, AndroidWeaponLight.Layer.CORE), from, to, 0.02F + 0.02F * k, 0xFFFFFF, (int) (200 * k));
            FxDraw.beam(pose.last(), AndroidWeaponLight.buffer(buffers, AndroidWeaponLight.Layer.GLOW), from, to, 0.05F + 0.07F * k, SHIELD, (int) (160 * k));
        }
        VertexConsumer glow = GlowDepth.of(buffers, FxDraw.WHITE);
        Entity shielded = medic.barrierTarget();
        int left = medic.barrierLeft();
        if (shielded != null && left > 0) {
            float fade = Mth.clamp(left / 20F, 0, 1);
            float shimmer = 0.75F + 0.25F * Mth.sin(time * 0.3F);
            Vec3 c = shielded.getPosition(partialTick).add(0, shielded.getBbHeight() * 0.5, 0).subtract(origin);
            float radius = shielded.getBbHeight() * 0.6F + 0.2F;
            pose.pushPose();
            pose.translate(c.x, c.y, c.z);
            FxDraw.billboard(pose, glow, camera, shielded.getBbHeight() * 0.8F + 0.3F, MedicAndroid.ACCENT, (int) (70 * fade * shimmer));
            FxDraw.gyroRings(pose, glow, radius, 0.05F, time, SHIELD, (int) (110 * fade * shimmer));
            pose.popPose();
        }
        // 鼓舞: 足もとから広がる輪（2重）
        float since = time - medic.rallyAt();
        if (medic.rallyAt() >= 0 && since >= 0 && since < 26) {
            float k = since / 26F;
            float r = (float) MedicAndroid.RALLY_RANGE * (1 - (1 - k) * (1 - k));
            int alpha = (int) (150 * (1 - k));
            pose.pushPose();
            pose.translate(0, 0.06, 0);
            FxDraw.ring(pose.last(), glow, Math.max(0, r - 0.35F), r, RALLY, 0, alpha);
            FxDraw.ring(pose.last(), glow, Math.max(0, r * 0.6F - 0.15F), r * 0.6F, RALLY, 0, alpha / 2);
            pose.popPose();
        }
        // 修理ドローン
        VertexConsumer body = buffers.getBuffer(RenderType.entityCutoutNoCull(FxDraw.WHITE));
        for (int i = 0; i < MedicAndroid.DRONES; i++) {
            int phase = medic.dronePhase(i);
            if (phase == MedicAndroid.DRONE_DOCKED) continue;
            Entity t = medic.droneTarget(i);
            Vec3 dock = medic.dock(i, partialTick);
            Vec3 hover = t == null ? dock : MedicAndroid.hover(t, i, time, partialTick);
            float elapsed = time - medic.droneStart(i);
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
                if (since2 < 7) {
                    float k = 1 - since2 / 7F;
                    Vec3 to = t.getPosition(partialTick).add(0, t.getBbHeight() * 0.55, 0).subtract(origin);
                    FxDraw.beam(pose.last(), glow, at, to, 0.03F + 0.04F * k, MedicAndroid.ACCENT, (int) (170 * k));
                    pose.pushPose();
                    pose.translate(to.x, to.y, to.z);
                    FxDraw.billboard(pose, glow, camera, 0.3F + 0.5F * (1 - k), CROSS, (int) (120 * k));
                    pose.popPose();
                }
            }
        }
    }

    /** 小さな修理ドローン: 白い機体、ミントの芯、4つの回転翼の光。 */
    private static void drone(PoseStack pose, VertexConsumer body, VertexConsumer glow, Quaternionf camera, Vec3 at, float time, int light) {
        pose.pushPose();
        pose.translate(at.x, at.y + 0.05 * Mth.sin(time * 0.4F), at.z);
        pose.mulPose(Axis.YP.rotationDegrees(time * 4));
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
        pose.translate(at.x, at.y + 0.05 * Mth.sin(time * 0.4F), at.z);
        FxDraw.billboard(pose, glow, camera, 0.14F, MedicAndroid.ACCENT, 200);
        pose.popPose();
    }
}
