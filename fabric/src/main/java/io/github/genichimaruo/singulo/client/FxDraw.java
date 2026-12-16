package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

/** Original shared billboard, ring and beam geometry. World depth stages are ported separately. */
final class FxDraw {
    static final ResourceLocation WHITE = SinguloFabric.id("textures/misc/white.png");
    private static final int FULL_BRIGHT = LightTexture.FULL_BRIGHT;

    private FxDraw() {}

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

    static void ring(PoseStack.Pose last, VertexConsumer vc, float inner, float outer, int rgb, int alphaIn, int alphaOut) {
        int seg = 40;
        for (int s = 0; s < seg; s++) {
            float a0 = Mth.TWO_PI * s / seg;
            float a1 = Mth.TWO_PI * (s + 1) / seg;
            float c0 = Mth.cos(a0);
            float s0 = Mth.sin(a0);
            float c1 = Mth.cos(a1);
            float s1 = Mth.sin(a1);
            vertex(vc, last, c0 * inner, 0, s0 * inner, rgb, alphaIn, FULL_BRIGHT, 0, 1, 0);
            vertex(vc, last, c0 * outer, 0, s0 * outer, rgb, alphaOut, FULL_BRIGHT, 0, 1, 0);
            vertex(vc, last, c1 * outer, 0, s1 * outer, rgb, alphaOut, FULL_BRIGHT, 0, 1, 0);
            vertex(vc, last, c1 * inner, 0, s1 * inner, rgb, alphaIn, FULL_BRIGHT, 0, 1, 0);
            vertex(vc, last, c1 * inner, 0, s1 * inner, rgb, alphaIn, FULL_BRIGHT, 0, -1, 0);
            vertex(vc, last, c1 * outer, 0, s1 * outer, rgb, alphaOut, FULL_BRIGHT, 0, -1, 0);
            vertex(vc, last, c0 * outer, 0, s0 * outer, rgb, alphaOut, FULL_BRIGHT, 0, -1, 0);
            vertex(vc, last, c0 * inner, 0, s0 * inner, rgb, alphaIn, FULL_BRIGHT, 0, -1, 0);
        }
    }

    static void beam(PoseStack.Pose last, VertexConsumer vc, Vec3 from, Vec3 to, float width, int rgb, int alpha) {
        Vec3 axis = to.subtract(from);
        if (axis.lengthSqr() < 1e-6) {
            return;
        }
        Vec3 dir = axis.normalize();
        Vec3 up = Math.abs(dir.y) > 0.95 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 side = dir.cross(up).normalize();
        Vec3 side2 = dir.cross(side).normalize();
        for (int k = 0; k < 4; k++) {
            double a = Math.PI / 4 * k;
            Vec3 o = side.scale(Math.cos(a)).add(side2.scale(Math.sin(a))).scale(width / 2);
            Vec3 n = side2.scale(Math.cos(a)).subtract(side.scale(Math.sin(a)));
            if (n.y < 0) {
                n = n.scale(-1);    // 上向きにそろえる（下向きの法線は暗く塗られる）
            }
            // 表と裏は同じ位置の面なので、同じ法線にする。違う法線だと明るさが違い、遠い順の並べ替えで
            // どちらが上に来るかが視点で入れ替わって、明るい面と暗い面がちらつく（最後の記録者の翼の骨など）
            float nx = (float) n.x;
            float ny = (float) n.y;
            float nz = (float) n.z;
            vertex(vc, last, (float) (from.x - o.x), (float) (from.y - o.y), (float) (from.z - o.z), rgb, alpha, FULL_BRIGHT, nx, ny, nz);
            vertex(vc, last, (float) (from.x + o.x), (float) (from.y + o.y), (float) (from.z + o.z), rgb, alpha, FULL_BRIGHT, nx, ny, nz);
            vertex(vc, last, (float) (to.x + o.x), (float) (to.y + o.y), (float) (to.z + o.z), rgb, alpha, FULL_BRIGHT, nx, ny, nz);
            vertex(vc, last, (float) (to.x - o.x), (float) (to.y - o.y), (float) (to.z - o.z), rgb, alpha, FULL_BRIGHT, nx, ny, nz);
            vertex(vc, last, (float) (to.x - o.x), (float) (to.y - o.y), (float) (to.z - o.z), rgb, alpha, FULL_BRIGHT, nx, ny, nz);
            vertex(vc, last, (float) (to.x + o.x), (float) (to.y + o.y), (float) (to.z + o.z), rgb, alpha, FULL_BRIGHT, nx, ny, nz);
            vertex(vc, last, (float) (from.x + o.x), (float) (from.y + o.y), (float) (from.z + o.z), rgb, alpha, FULL_BRIGHT, nx, ny, nz);
            vertex(vc, last, (float) (from.x - o.x), (float) (from.y - o.y), (float) (from.z - o.z), rgb, alpha, FULL_BRIGHT, nx, ny, nz);
        }
    }

    static void vertex(VertexConsumer vc, PoseStack.Pose last, float x, float y, float z, int rgb, int alpha,
                               int light, float nx, float ny, float nz) {
        uvVertex(vc, last, x, y, z, 0, 0, light, rgb, alpha, nx, ny, nz);
    }

    static void uvVertex(VertexConsumer vc, PoseStack.Pose p, float x, float y, float z, float u, float v, int light,
                               int rgb, int alpha, float nx, float ny, float nz) {
        uvVertex(vc, p, x, y, z, u, v, light, (rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF, alpha, nx, ny, nz);
    }

    static void uvVertex(VertexConsumer vc, PoseStack.Pose p, float x, float y, float z, float u, float v, int light,
                         int red, int green, int blue, int alpha, float nx, float ny, float nz) {
        vc.addVertex(p, x, y, z).setColor(red, green, blue, alpha).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(p, nx, ny, nz);
    }
}
