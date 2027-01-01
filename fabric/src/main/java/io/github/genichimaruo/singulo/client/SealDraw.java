package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** Original seal mesh helpers without the unported world-render pipeline. */
final class SealDraw {
    private SealDraw() {}
    static final ResourceLocation WHITE = SinguloFabric.id("textures/misc/white.png");
    static final int FULL_BRIGHT = LightTexture.FULL_BRIGHT;


    static void vertex(VertexConsumer vc, PoseStack.Pose last, float x, float y, float z, int rgb, int alpha,
                               int light, float nx, float ny, float nz) {
        uvVertex(vc, last, x, y, z, 0, 0, light, rgb, alpha, nx, ny, nz);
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

    static void pixelBox(PoseStack pose, VertexConsumer vc, float x0, float y0, float z0, float x1, float y1, float z1,
                         float px0, float py0, float pz0, float px1, float py1, float pz1, int light, int rgb) {
        PoseStack.Pose p = pose.last();
        float u0 = px0 / 16, u1 = px1 / 16, w0 = pz0 / 16, w1 = pz1 / 16;
        float vTop = (16 - py1) / 16, vBottom = (16 - py0) / 16;
        // 下・上: u は x、v は z
        uvQuad(vc, p, light, rgb, 0, -1, 0, x0, y0, z0, u0, w0, x1, y0, z0, u1, w0, x1, y0, z1, u1, w1, x0, y0, z1, u0, w1);
        uvQuad(vc, p, light, rgb, 0, 1, 0, x0, y1, z1, u0, w1, x1, y1, z1, u1, w1, x1, y1, z0, u1, w0, x0, y1, z0, u0, w0);
        // 北・南: u は x、v は上から
        uvQuad(vc, p, light, rgb, 0, 0, -1, x0, y1, z0, u1, vTop, x1, y1, z0, u0, vTop, x1, y0, z0, u0, vBottom, x0, y0, z0, u1, vBottom);
        uvQuad(vc, p, light, rgb, 0, 0, 1, x0, y0, z1, u0, vBottom, x1, y0, z1, u1, vBottom, x1, y1, z1, u1, vTop, x0, y1, z1, u0, vTop);
        // 西・東: u は z、v は上から
        uvQuad(vc, p, light, rgb, -1, 0, 0, x0, y0, z0, w0, vBottom, x0, y0, z1, w1, vBottom, x0, y1, z1, w1, vTop, x0, y1, z0, w0, vTop);
        uvQuad(vc, p, light, rgb, 1, 0, 0, x1, y1, z0, w1, vTop, x1, y1, z1, w0, vTop, x1, y0, z1, w0, vBottom, x1, y0, z0, w1, vBottom);
    }

    private static void uvQuad(VertexConsumer vc, PoseStack.Pose p, int light, int rgb, float nx, float ny, float nz,
                               float ax, float ay, float az, float au, float av, float bx, float by, float bz, float bu, float bv,
                               float cx, float cy, float cz, float cu, float cv, float dx, float dy, float dz, float du, float dv) {
        uvVertex(vc, p, ax, ay, az, au, av, light, rgb, 255, nx, ny, nz);
        uvVertex(vc, p, bx, by, bz, bu, bv, light, rgb, 255, nx, ny, nz);
        uvVertex(vc, p, cx, cy, cz, cu, cv, light, rgb, 255, nx, ny, nz);
        uvVertex(vc, p, dx, dy, dz, du, dv, light, rgb, 255, nx, ny, nz);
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

    static int lerpRgb(int a, int b, float k) {
        k = Mth.clamp(k, 0, 1);
        int r = (int) (((a >> 16) & 0xFF) + (((b >> 16) & 0xFF) - ((a >> 16) & 0xFF)) * k);
        int g = (int) (((a >> 8) & 0xFF) + (((b >> 8) & 0xFF) - ((a >> 8) & 0xFF)) * k);
        int bl = (int) ((a & 0xFF) + ((b & 0xFF) - (a & 0xFF)) * k);
        return (r << 16) | (g << 8) | bl;
    }

}
