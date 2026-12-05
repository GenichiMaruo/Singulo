package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.genichimaruo.singulo.raid.DropPod;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * 防衛戦の降下ポッド（0.25.0）。遺構の印刷台の外装を縦に伸ばした筒で、落ちる間は上へ光の尾を引く。
 * 着地すると上半分が開いて沈み、消えていく。
 */
public class DropPodRenderer extends EntityRenderer<DropPod> {
    public DropPodRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public ResourceLocation getTextureLocation(DropPod entity) {
        return FxDraw.WHITE;
    }

    @Override
    public void render(DropPod e, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        var block = SinguloBlocks.RUIN_ANDROID_FABRICATOR.get().defaultBlockState();
        int landed = e.landedTicks();
        float open = landed < 0 ? 0 : Mth.clamp((landed + partialTick) / 12F, 0, 1);
        float sink = landed < 0 ? 0 : Mth.clamp((landed + partialTick - 40) / 40F, 0, 1);
        pose.pushPose();
        pose.translate(0, -sink * 1.6, 0);
        // 下半分（台）
        pose.pushPose();
        pose.scale(1.1F, 0.9F, 1.1F);
        pose.translate(-0.5, 0, -0.5);
        Minecraft.getInstance().getBlockRenderer().renderSingleBlock(block, pose, buffers, light, OverlayTexture.NO_OVERLAY);
        pose.popPose();
        // 上半分（ふた）: 開くと横へずれて傾く
        pose.pushPose();
        pose.translate(open * 0.9, 0.9 - open * 0.3, 0);
        pose.mulPose(com.mojang.math.Axis.ZP.rotationDegrees(-open * 35));
        pose.scale(1.1F, 0.9F, 1.1F);
        pose.translate(-0.5, 0, -0.5);
        Minecraft.getInstance().getBlockRenderer().renderSingleBlock(block, pose, buffers, light, OverlayTexture.NO_OVERLAY);
        pose.popPose();
        pose.popPose();
        if (landed < 0) {
            FxDraw.beam(pose.last(), FxDraw.glow(buffers), new Vec3(0, 1.8, 0), new Vec3(0, 7, 0), 0.5F, 0xFF9A50, 150);
        }
        super.render(e, yaw, partialTick, pose, buffers, light);
    }
}
