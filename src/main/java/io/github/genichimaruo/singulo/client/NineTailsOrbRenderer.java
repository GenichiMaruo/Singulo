package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.ruin.NineTailsOrb;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 九尾の飛び道具。実体のある光芯を透ける炎で包む。
 * <ul>
 *   <li>弾: 進む向きに長い光の矢（白い芯と水色の外側）と、後ろへ伸びる尾</li>
 *   <li>狐火: こちらを向いた、ゆらめく青白い炎（重ねた菱形と、上へ伸びる炎の先）</li>
 *   <li>砲弾: 空から落ちる光の筋と、床の落ちる所の円（落ちるほど満ちて、縁が点滅する）</li>
 * </ul>
 */
public class NineTailsOrbRenderer extends EntityRenderer<NineTailsOrb> {
    private static final ResourceLocation NONE = Singulo.id("textures/entity/nine_tails_glow.png");
    private static final int[] WHITE = {230, 248, 255}, CYAN = {100, 205, 255};

    public NineTailsOrbRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 0;
    }

    @Override
    public ResourceLocation getTextureLocation(NineTailsOrb entity) {
        return NONE;
    }

    @Override
    public void render(NineTailsOrb e, float yaw, float pt, PoseStack pose, MultiBufferSource buffers, int light) {
        super.render(e, yaw, pt, pose, buffers, light);
        if (NineTailsLight.drawWithEntity()) {
            draw(e, pt, pose, buffers.getBuffer(JetForgeRenderTypes.GLOW), entityRenderDispatcher.cameraOrientation());
        }
    }

    static void draw(NineTailsOrb e, float pt, PoseStack pose, VertexConsumer vc, Quaternionf cameraRotation) {
        float age = e.tickCount + pt;
        switch (e.kind()) {
            case NineTailsOrb.SHOT -> shot(e, pose, vc, age);
            case NineTailsOrb.FOXFIRE -> foxfire(pose, vc, age, e.getId(), cameraRotation);
            case NineTailsOrb.SHELL -> shell(e, pt, pose, vc, age);
            default -> {
            }
        }
    }

    private static void shot(NineTailsOrb e, PoseStack pose, VertexConsumer vc, float age) {
        Vec3 v = e.getDeltaMovement();
        if (v.lengthSqr() < 1e-6) {
            v = new Vec3(0, 0, 1);
        }
        Vector3f u = new Vector3f((float) v.x, (float) v.y, (float) v.z).normalize();
        pose.pushPose();
        pose.mulPose(new Quaternionf().rotationTo(0, 0, 1, u.x, u.y, u.z));
        Matrix4f m = pose.last().pose();
        float flick = 1 + 0.15F * Mth.sin(age * 2.1F);
        cross(m, vc, 0.6F, -0.6F, 0.28F * flick, CYAN, 0.55F);
        cross(m, vc, -0.4F, -2.0F, 0.18F, CYAN, 0.25F);                   // 後ろの尾
        cross(m, vc, 0.5F, -0.4F, 0.12F * flick, WHITE, 1);              // 芯
        pose.popPose();
    }

    private static void foxfire(PoseStack pose, VertexConsumer vc, float age, int seed, Quaternionf cameraRotation) {
        pose.pushPose();
        pose.translate(0, 0.25, 0);
        pose.mulPose(cameraRotation);
        Matrix4f m = pose.last().pose();
        float f = 1 + 0.12F * Mth.sin(age * 0.9F + seed) + 0.06F * Mth.sin(age * 2.3F + seed * 3);
        diamond(m, vc, 0, 0, 0.42F * f, 0.42F * f, CYAN, 0.35F);
        diamond(m, vc, 0, 0.05F, 0.26F * f, 0.32F * f, CYAN, 0.6F);
        // 上へ伸びてゆらめく炎の先
        float sway = 0.06F * Mth.sin(age * 0.7F + seed);
        tri(m, vc, -0.2F * f, 0.15F, 0.2F * f, 0.15F, sway, 0.75F * f, CYAN, 0.55F);
        tri(m, vc, -0.1F * f, 0.12F, 0.1F * f, 0.12F, sway * 1.4F, 0.5F * f, WHITE, 0.7F);
        diamond(m, vc, 0, 0.02F, 0.12F * f, 0.16F * f, WHITE, 1);
        pose.popPose();
    }

    private static void shell(NineTailsOrb e, float pt, PoseStack pose, VertexConsumer vc, float age) {
        Vec3 land = e.target();
        Vec3 here = e.getPosition(pt);
        Matrix4f m = pose.last().pose();
        float k = e.shellProgress(pt);
        // 床の落ちる所の円（ボスの位置からの差で描く）
        float gx = (float) (land.x - here.x), gy = (float) (land.y - here.y) + 0.04F, gz = (float) (land.z - here.z);
        float r = (float) NineTailsOrb.SHELL_RADIUS;
        boolean blink = k > 0.7F && Mth.sin(age * 2.0F) > 0;
        ring(m, vc, gx, gy, gz, r - 0.2F, r, blink ? WHITE : CYAN, 0.6F);
        ring(m, vc, gx, gy - 0.005F, gz, 0, r * k, CYAN, 0.2F + 0.2F * k);
        // 空から落ちる光の筋（砲弾と、その後ろの尾）
        pose.pushPose();
        pose.mulPose(new Quaternionf().rotationTo(0, 0, 1, 0, -1, 0));
        Matrix4f s = pose.last().pose();
        cross(s, vc, -0.3F, -3.0F, 0.15F, CYAN, 0.35F);
        cross(s, vc, 0.4F, -0.3F, 0.2F, WHITE, 1);
        pose.popPose();
    }

    // ------------------------------------------------------------------ 光る面（両面）

    private static void v(Matrix4f m, VertexConsumer vc, float x, float y, float z, int[] c, float a) {
        vc.vertex(m, x, y, z).color(c[0], c[1], c[2], Mth.clamp((int) (a * 255), 0, 255)).endVertex();
    }

    private static void quad(Matrix4f m, VertexConsumer vc, float[] a, float[] b, float[] c, float[] d, int[] col, float alpha) {
        v(m, vc, a[0], a[1], a[2], col, alpha);
        v(m, vc, b[0], b[1], b[2], col, alpha);
        v(m, vc, c[0], c[1], c[2], col, alpha);
        v(m, vc, d[0], d[1], d[2], col, alpha);
    }

    /** Z 軸に沿った十字の帯（z1 から z0、太さ w）。 */
    private static void cross(Matrix4f m, VertexConsumer vc, float z1, float z0, float w, int[] col, float alpha) {
        quad(m, vc, new float[] {-w, 0, z0}, new float[] {-w, 0, z1}, new float[] {w, 0, z1}, new float[] {w, 0, z0}, col, alpha);
        quad(m, vc, new float[] {0, -w, z0}, new float[] {0, -w, z1}, new float[] {0, w, z1}, new float[] {0, w, z0}, col, alpha);
    }

    private static void diamond(Matrix4f m, VertexConsumer vc, float cx, float cy, float rx, float ry, int[] col, float alpha) {
        quad(m, vc, new float[] {cx, cy + ry, 0}, new float[] {cx - rx, cy, 0}, new float[] {cx, cy - ry, 0}, new float[] {cx + rx, cy, 0},
                col, alpha);
    }

    private static void tri(Matrix4f m, VertexConsumer vc, float x0, float y0, float x1, float y1, float tx, float ty, int[] col, float alpha) {
        quad(m, vc, new float[] {x0, y0, 0}, new float[] {x1, y1, 0}, new float[] {tx, ty, 0}, new float[] {tx, ty, 0}, col, alpha);
    }

    private static void ring(Matrix4f m, VertexConsumer vc, float cx, float y, float cz, float r0, float r1, int[] col, float alpha) {
        int n = 28;
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * i / n, b = Math.PI * 2 * (i + 1) / n;
            float ca = (float) Math.cos(a), sa = (float) Math.sin(a), cb = (float) Math.cos(b), sb = (float) Math.sin(b);
            quad(m, vc, new float[] {cx + ca * r0, y, cz + sa * r0}, new float[] {cx + ca * r1, y, cz + sa * r1},
                    new float[] {cx + cb * r1, y, cz + sb * r1}, new float[] {cx + cb * r0, y, cz + sb * r0}, col, alpha);
        }
    }
}
