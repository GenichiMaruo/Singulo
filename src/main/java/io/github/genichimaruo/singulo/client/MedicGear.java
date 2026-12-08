package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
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
 * <li>救護の背嚢: バックパック（内蔵）の背に白い板と、ミントに光る十字。</li>
 * <li>修理の照射器: 右の前腕の手首寄りに巻いた白い筒と、前を向くミントのレンズ。修理・障壁の仕草の間は強く光る。</li>
 * <li>光の筋（世界の座標）: 照射器から相手へ。修理はミント、給電は淡い水色、障壁は白。</li>
 * <li>障壁: 張った相手の体のまわりに、淡いミントの光の殻（割れるか時間が過ぎると消える）。</li>
 * </ul>
 */
final class MedicGear {
    private static final int WHITE = 0xE8ECF2, LIGHT = 0xCFD6E0, DARK = 0x3A4050;
    private static final int FEED = 0x9AE8FF, SHIELD = 0xE8FFF4;

    private MedicGear() {}

    static void renderGear(AndroidModel m, PoseStack pose, MultiBufferSource buffers, int light, MedicAndroid medic, float partialTick, float age) {
        boolean busy = medic.beamFlash() > 0 || medic.state() == MedicAndroid.STATE_REPAIR || medic.state() == MedicAndroid.STATE_BARRIER;
        float pulse = 0.7F + 0.3F * Mth.sin(age * (busy ? 0.6F : 0.15F));
        int a = (int) ((busy ? 230 : 150) * pulse);

        // 救護の背嚢: 背の白い板と十字
        if (m.backpack.visible) {
            pose.pushPose();
            m.toBackpack(pose);
            pose.scale(1 / 16F, 1 / 16F, 1 / 16F);
            VertexConsumer body = buffers.getBuffer(RenderType.entityCutoutNoCull(FxDraw.WHITE));
            FxDraw.box(pose, body, -2.2F, -6.2F, 3.0F, 2.2F, -1.8F, 3.2F, light, WHITE);
            VertexConsumer fx = AndroidWeaponLight.lightning(buffers, AndroidWeaponLight.Layer.GLOW);
            AndroidRenderer.glowBox(pose, fx, -0.45F, -5.5F, 3.2F, 0.45F, -2.5F, 3.32F, MedicAndroid.ACCENT, a);
            AndroidRenderer.glowBox(pose, fx, -1.5F, -4.45F, 3.2F, 1.5F, -3.55F, 3.32F, MedicAndroid.ACCENT, a);
            pose.popPose();
        }

        // 右腕の照射器
        pose.pushPose();
        m.toRightForearm(pose);
        pose.scale(1 / 16F, 1 / 16F, 1 / 16F);
        VertexConsumer body = buffers.getBuffer(RenderType.entityCutoutNoCull(FxDraw.WHITE));
        FxDraw.box(pose, body, -1.75F, 2.0F, -1.75F, 1.75F, 4.2F, 1.75F, light, WHITE);
        FxDraw.box(pose, body, -1.85F, 2.6F, -1.85F, 1.85F, 3.0F, 1.85F, light, DARK);              // 継ぎ目の帯
        FxDraw.box(pose, body, -0.7F, 2.4F, -2.35F, 0.7F, 3.8F, -1.75F, light, LIGHT);              // レンズの枠
        VertexConsumer fx = AndroidWeaponLight.lightning(buffers, AndroidWeaponLight.Layer.GLOW);
        AndroidRenderer.glowBox(pose, fx, -0.45F, 2.65F, -2.45F, 0.45F, 3.55F, -2.3F, MedicAndroid.ACCENT, Math.min(255, a + 20));
        pose.popPose();
    }

    /** 光の筋と障壁（pose は描いている個体の位置が原点）。 */
    static void renderFx(MedicAndroid medic, float partialTick, PoseStack pose, MultiBufferSource buffers, Quaternionf camera) {
        Vec3 origin = medic.getPosition(partialTick);
        Entity target = medic.beamTarget();
        int flash = medic.beamFlash();
        if (target != null && flash > 0 && medic.beamKind() != MedicAndroid.BEAM_NONE) {
            float k = Mth.clamp((flash - partialTick) / MedicAndroid.FLASH, 0, 1);
            int rgb = switch (medic.beamKind()) {
                case MedicAndroid.BEAM_FEED -> FEED;
                case MedicAndroid.BEAM_BARRIER -> SHIELD;
                default -> MedicAndroid.ACCENT;
            };
            Vec3 from = medic.emitter().subtract(medic.position());
            Vec3 to = target.getPosition(partialTick).add(0, target.getBbHeight() * 0.55, 0).subtract(origin);
            FxDraw.beam(pose.last(), AndroidWeaponLight.buffer(buffers, AndroidWeaponLight.Layer.CORE), from, to, 0.02F + 0.02F * k, 0xFFFFFF, (int) (200 * k));
            FxDraw.beam(pose.last(), AndroidWeaponLight.buffer(buffers, AndroidWeaponLight.Layer.GLOW), from, to, 0.05F + 0.07F * k, rgb, (int) (160 * k));
        }
        Entity shielded = medic.barrierTarget();
        int left = medic.barrierLeft();
        if (shielded != null && left > 0) {
            float fade = Mth.clamp(left / 20F, 0, 1);
            float shimmer = 0.75F + 0.25F * Mth.sin((medic.tickCount + partialTick) * 0.3F);
            Vec3 c = shielded.getPosition(partialTick).add(0, shielded.getBbHeight() * 0.5, 0).subtract(origin);
            VertexConsumer glow = GlowDepth.of(buffers, FxDraw.WHITE);
            pose.pushPose();
            pose.translate(c.x, c.y, c.z);
            FxDraw.billboard(pose, glow, camera, shielded.getBbHeight() * 0.8F + 0.3F, MedicAndroid.ACCENT, (int) (70 * fade * shimmer));
            pose.popPose();
        }
    }
}
