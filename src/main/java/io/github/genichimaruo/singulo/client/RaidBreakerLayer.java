package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.util.Mth;

/**
 * 防衛戦の破砕型の装甲（0.27.0）。ほかの部隊と見分けられるよう、胸板・両肩の大きな肩当て・すね当てと膝当てを重ね、
 * 継ぎ目に橙の警告の光を通す。振り切りの構え（{@link RuinAndroid#RAID_FX_SHRUG}。妨害を何度も受けたあと、次の一撃まで
 * 妨害を受けない）の間は、光が赤白く速く脈打つ（足もとの輪は {@link AndroidRaidFx}）。
 * 寸法は模型の画素（1/16）。前は -z。
 */
final class RaidBreakerLayer extends RenderLayer<RuinAndroid, AndroidModel> {
    static final int STEEL = 0x434952, STEEL_DARK = 0x2C3038, STEEL_EDGE = 0x6A717C, AMBER = 0xFFA040, HOT = 0xFFE0C8;

    RaidBreakerLayer(RenderLayerParent<RuinAndroid, AndroidModel> parent) {
        super(parent);
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, RuinAndroid android, float limbSwing, float limbSwingAmount,
                       float partialTick, float age, float netHeadYaw, float headPitch) {
        if (!android.raidFx(RuinAndroid.RAID_FX_BREAKER) || android.isInvisible() || !android.printed()) {
            return;
        }
        boolean shrug = android.raidFx(RuinAndroid.RAID_FX_SHRUG);
        boolean jammed = android.jammed();
        float pulse = shrug ? 0.6F + 0.4F * Mth.sin(age * 0.9F) : 0.8F + 0.2F * Mth.sin(age * 0.15F);
        int glowRgb = shrug ? FxDraw.lerpRgb(AMBER, HOT, 0.5F + 0.5F * Mth.sin(age * 0.9F)) : AMBER;
        int glowA = jammed ? 40 : (int) ((shrug ? 255 : 170) * pulse);
        VertexConsumer body = buffers.getBuffer(RenderType.entityCutoutNoCull(FxDraw.WHITE));
        VertexConsumer glow = AndroidWeaponLight.buffer(buffers, AndroidWeaponLight.Layer.GLOW);
        AndroidModel m = getParentModel();

        // 胸板と、横に走る警告の光
        pose.pushPose();
        m.toTorso(pose);
        px(pose, body, -3.5F, -7.9F, -2.3F, 3.5F, -3.6F, -1.5F, light, STEEL);
        px(pose, body, -3.6F, -8.1F, -2.2F, 3.6F, -7.7F, -1.4F, light, STEEL_EDGE);      // 襟の縁
        px(pose, body, -2.2F, -3.6F, -2.0F, 2.2F, -2.6F, -1.5F, light, STEEL_DARK);      // みぞおちの板
        px(pose, glow, -3.0F, -6.1F, -2.35F, 3.0F, -5.6F, -2.3F, FxDraw.FULL_BRIGHT, glowRgb, glowA);
        px(pose, glow, -0.5F, -5.6F, -2.35F, 0.5F, -4.0F, -2.3F, FxDraw.FULL_BRIGHT, glowRgb, glowA);
        pose.popPose();

        // 両肩の大きな肩当て（上に重ねた板と、前の光る目）
        for (boolean left : new boolean[] {true, false}) {
            pose.pushPose();
            m.toArm(pose, left);
            float out = left ? 1 : -1;
            px(pose, body, -1.9F, -1.7F, -1.9F, 1.9F, 1.3F, 1.9F, light, STEEL);
            px(pose, body, Math.min(-1.2F * out, 2.3F * out), -2.3F, -1.5F, Math.max(-1.2F * out, 2.3F * out), -1.7F, 1.5F, light, STEEL_EDGE);
            px(pose, glow, -0.5F, -0.9F, -1.95F, 0.5F, 0.1F, -1.9F, FxDraw.FULL_BRIGHT, glowRgb, glowA);
            pose.popPose();
        }

        // すね当てと膝当て
        for (boolean left : new boolean[] {true, false}) {
            pose.pushPose();
            m.toShin(pose, left);
            px(pose, body, -1.8F, 0.6F, -2.1F, 1.8F, 4.8F, -1.5F, light, STEEL);
            px(pose, body, -1.4F, -0.7F, -2.2F, 1.4F, 0.6F, -1.5F, light, STEEL_EDGE);
            px(pose, glow, -1.2F, 2.4F, -2.15F, 1.2F, 2.8F, -2.1F, FxDraw.FULL_BRIGHT, glowRgb, glowA);
            pose.popPose();
        }
    }

    /** 画素（1/16）で測った箱。 */
    private static void px(PoseStack pose, VertexConsumer vc, float x0, float y0, float z0, float x1, float y1, float z1, int light, int rgb) {
        px(pose, vc, x0, y0, z0, x1, y1, z1, light, rgb, 255);
    }

    private static void px(PoseStack pose, VertexConsumer vc, float x0, float y0, float z0, float x1, float y1, float z1, int light, int rgb,
                           int alpha) {
        FxDraw.box(pose, vc, x0 / 16, y0 / 16, z0 / 16, x1 / 16, y1 / 16, z1 / 16, light, rgb, alpha);
    }
}
