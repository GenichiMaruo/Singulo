package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.genichimaruo.singulo.Singulo;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * 素材を貼った箱を集めて、素材ごとにまとめて描く（描き方を切り替えると、前の入れ物が使えなくなるため）。
 * 座標は今の PoseStack の単位のまま。素材は 16 単位で1枚を繰り返して貼る（ポッドは 1/16 ブロックの単位で組む）。
 */
final class PodMesh {
    static final int HULL = 0, FRAME = 1, STRIPE = 2, SHIELD = 3, GLOW = 4, INTERIOR = 5, VENT = 6;
    private static final String[] NAMES = {"hull", "frame", "stripe", "shield", "glow", "interior", "vent"};
    private static final ResourceLocation[] TEXTURES = new ResourceLocation[NAMES.length];

    static {
        for (int i = 0; i < NAMES.length; i++) TEXTURES[i] = Singulo.id("textures/entity/raid_pod/" + NAMES[i] + ".png");
    }

    private record Part(Matrix4f pose, Matrix3f normal, float x0, float y0, float z0, float x1, float y1, float z1) {}

    private final List<List<Part>> parts = new ArrayList<>();
    private final int light;

    PodMesh(int light) {
        this.light = light;
        for (int i = 0; i < NAMES.length; i++) parts.add(new ArrayList<>());
    }

    /** 今の向きと位置で、material の箱を足す（角は小さい方・大きい方の順でなくてもよい）。 */
    void box(PoseStack pose, int material, float x0, float y0, float z0, float x1, float y1, float z1) {
        parts.get(material).add(new Part(new Matrix4f(pose.last().pose()), new Matrix3f(pose.last().normal()),
                Math.min(x0, x1), Math.min(y0, y1), Math.min(z0, z1), Math.max(x0, x1), Math.max(y0, y1), Math.max(z0, z1)));
    }

    void emit(MultiBufferSource buffers) {
        for (int m = 0; m < NAMES.length; m++) {
            List<Part> list = parts.get(m);
            if (list.isEmpty()) continue;
            VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURES[m]));
            int l = m == GLOW ? FxDraw.FULL_BRIGHT : light;
            for (Part p : list) faces(vc, p, l);
        }
    }

    private static void faces(VertexConsumer vc, Part p, int light) {
        float x0 = p.x0, y0 = p.y0, z0 = p.z0, x1 = p.x1, y1 = p.y1, z1 = p.z1;
        final float s = 1 / 16F;
        // 下・上: u = x, v = z。前・後: u = x, v = -y。左・右: u = z, v = -y
        quad(vc, p, light, 0, -1, 0, x0, y0, z1, x0 * s, z1 * s, x1, y0, z1, x1 * s, z1 * s, x1, y0, z0, x1 * s, z0 * s, x0, y0, z0, x0 * s, z0 * s);
        quad(vc, p, light, 0, 1, 0, x0, y1, z0, x0 * s, z0 * s, x1, y1, z0, x1 * s, z0 * s, x1, y1, z1, x1 * s, z1 * s, x0, y1, z1, x0 * s, z1 * s);
        quad(vc, p, light, 0, 0, -1, x1, y1, z0, x1 * s, -y1 * s, x0, y1, z0, x0 * s, -y1 * s, x0, y0, z0, x0 * s, -y0 * s, x1, y0, z0, x1 * s, -y0 * s);
        quad(vc, p, light, 0, 0, 1, x0, y1, z1, x0 * s, -y1 * s, x1, y1, z1, x1 * s, -y1 * s, x1, y0, z1, x1 * s, -y0 * s, x0, y0, z1, x0 * s, -y0 * s);
        quad(vc, p, light, -1, 0, 0, x0, y1, z0, z0 * s, -y1 * s, x0, y1, z1, z1 * s, -y1 * s, x0, y0, z1, z1 * s, -y0 * s, x0, y0, z0, z0 * s, -y0 * s);
        quad(vc, p, light, 1, 0, 0, x1, y1, z1, z1 * s, -y1 * s, x1, y1, z0, z0 * s, -y1 * s, x1, y0, z0, z0 * s, -y0 * s, x1, y0, z1, z1 * s, -y0 * s);
    }

    private static void quad(VertexConsumer vc, Part p, int light, float nx, float ny, float nz,
                             float ax, float ay, float az, float au, float av, float bx, float by, float bz, float bu, float bv,
                             float cx, float cy, float cz, float cu, float cv, float dx, float dy, float dz, float du, float dv) {
        Vector3f n = p.normal.transform(new Vector3f(nx, ny, nz)).normalize();
        vertex(vc, p, light, n, ax, ay, az, au, av);
        vertex(vc, p, light, n, bx, by, bz, bu, bv);
        vertex(vc, p, light, n, cx, cy, cz, cu, cv);
        vertex(vc, p, light, n, dx, dy, dz, du, dv);
    }

    private static void vertex(VertexConsumer vc, Part p, int light, Vector3f n, float x, float y, float z, float u, float v) {
        vc.addVertex(p.pose, x, y, z).setColor(255, 255, 255, 255).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                .setNormal(n.x, n.y, n.z);
    }
}
