package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.genichimaruo.singulo.ruin.HorizonBolt;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Quaternionf;
import io.github.genichimaruo.singulo.fabric.SinguloFabric;

/** 光弾: 白く光る芯と、撃った側の色のにじみ（脈打つ）。 */
public class HorizonBoltRenderer extends EntityRenderer<HorizonBolt> {
    static final ResourceLocation WHITE = SinguloFabric.id("textures/misc/white.png");
    private static final int FULL_BRIGHT = 0xF000F0;

    public HorizonBoltRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(HorizonBolt bolt, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        float t = bolt.tickCount + partialTick;
        float pulse = 1 + 0.15F * Mth.sin(t * 1.3F);
        pose.pushPose();
        pose.translate(0, bolt.getBbHeight() / 2, 0);
        VertexConsumer vc = buffers.getBuffer(RenderType.entityTranslucentEmissive(WHITE));
        var camera = entityRenderDispatcher.cameraOrientation();
        float size = bolt.size();
        int rgb = bolt.color();
        int core = 0xFFFFFF;
        int mid = ((((rgb >> 16) & 0xFF) + 255) / 2 << 16) | ((((rgb >> 8) & 0xFF) + 255) / 2 << 8) | (((rgb & 0xFF) + 255) / 2);
        billboard(pose, vc, camera, 0.9F * pulse * size, rgb, 90);
        billboard(pose, vc, camera, 0.5F * pulse * size, mid, 180);
        billboard(pose, vc, camera, 0.24F * size, core, 255);
        pose.popPose();
        super.render(bolt, yaw, partialTick, pose, buffers, light);
    }

    @Override
    public ResourceLocation getTextureLocation(HorizonBolt bolt) {
        return WHITE;
    }
    static void billboard(PoseStack pose, VertexConsumer vc, Quaternionf camera, float size, int rgb, int alpha) {
        pose.pushPose();
        pose.mulPose(camera);
        PoseStack.Pose last = pose.last();
        float r = size * 0.6F;
        int seg = 20;
        // 内側（芯: 明るさそのまま → 半分）と外側（半分 → 0）の2つの帯
        float[][] bands = {{0F, 0.32F, 1F, 0.55F}, {0.32F, 1F, 0.55F, 0F}};
        for (float[] b : bands) {
            for (int k = 0; k < seg; k++) {
                float a0 = Mth.TWO_PI * k / seg;
                float a1 = Mth.TWO_PI * (k + 1) / seg;
                float c0 = Mth.cos(a0), s0 = Mth.sin(a0), c1 = Mth.cos(a1), s1 = Mth.sin(a1);
                int ai = (int) (alpha * b[2]);
                int ao = (int) (alpha * b[3]);
                vertex(vc, last, c0 * r * b[0], s0 * r * b[0], 0, rgb, ai, FULL_BRIGHT, 0, 0, 1);
                vertex(vc, last, c0 * r * b[1], s0 * r * b[1], 0, rgb, ao, FULL_BRIGHT, 0, 0, 1);
                vertex(vc, last, c1 * r * b[1], s1 * r * b[1], 0, rgb, ao, FULL_BRIGHT, 0, 0, 1);
                vertex(vc, last, c1 * r * b[0], s1 * r * b[0], 0, rgb, ai, FULL_BRIGHT, 0, 0, 1);
            }
        }
        pose.popPose();
    }

    private static void vertex(VertexConsumer vc, PoseStack.Pose pose, float x, float y, float z,
                               int rgb, int alpha, int light, float nx, float ny, float nz) {
        vc.addVertex(pose, x, y, z).setColor(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, alpha)
                .setUv(0, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
    }
}
