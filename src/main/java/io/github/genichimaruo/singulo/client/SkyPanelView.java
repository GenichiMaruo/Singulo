package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.genichimaruo.singulo.mixin.GameRendererAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;

/** パネルの頂点は動かさず、画面の同じ方向には歩行中も天球の同じ点を映す。 */
final class SkyPanelView {
    private final PoseStack bob = new PoseStack();
    private final Matrix4f rotation = new Matrix4f();
    private Vec3 eye;
    private Direction normal, u, v;
    private final Vector3d center = new Vector3d(), du = new Vector3d(), dv = new Vector3d();
    // 地平線をまたぐ四角形を切ったときだけ使う。各半球に残る頂点は最大5個。
    private final float[] a = new float[4], b = new float[4], cutA = new float[5], cutB = new float[5];
    private final double[] heights = new double[4];

    void reset() { eye = null; }

    Vec3 eye() {
        if (eye != null) return eye;
        var mc = Minecraft.getInstance();
        var camera = mc.gameRenderer.getMainCamera();
        eye = camera.position();
        rotation.identity();
        var cameraState = mc.gameRenderer.getGameRenderState().levelRenderState.cameraRenderState;
        if (!mc.options.bobView().get() || cameraState == null || !cameraState.initialized
                || cameraState.entityRenderState == null || !cameraState.entityRenderState.isPlayer) return eye;

        // バニラは視点座標とは別に、投影時に B (歩行の平行移動と傾き) を掛ける。
        // カメラの向き C で C B C⁻¹ に戻し、平行移動は仮想の視点、回転は各面の2軸に反映する。
        bob.setIdentity();
        ((GameRendererAccessor) mc.gameRenderer).singulo$bobView(cameraState, bob);
        var orientation = camera.rotation();
        rotation.rotation(orientation).mul(bob.last().pose()).rotate(orientation.conjugate(new Quaternionf()));
        Vector3f offset = rotation.invertAffine(new Matrix4f()).getTranslation(new Vector3f());
        eye = eye.add(offset.x, offset.y, offset.z);
        return eye;
    }

    void begin(Direction normal, Direction u, Direction v, Vec3 localEye) {
        this.normal = normal;
        this.u = u;
        this.v = v;
        double d = ArtificialSkyPanelRenderer.OFFSET;
        rotate(center, d * normal.getStepX() - localEye.x, d * normal.getStepY() - localEye.y, d * normal.getStepZ() - localEye.z);
        rotate(du, u.getStepX(), u.getStepY(), u.getStepZ());
        rotate(dv, v.getStepX(), v.getStepY(), v.getStepZ());
    }

    private void rotate(Vector3d out, double x, double y, double z) {
        out.set(rotation.m00() * x + rotation.m10() * y + rotation.m20() * z,
                rotation.m01() * x + rotation.m11() * y + rotation.m21() * z,
                rotation.m02() * x + rotation.m12() * y + rotation.m22() * z);
    }

    void quad(VertexConsumer vc, PoseStack.Pose pose, float a0, float a1, float b0, float b1) {
        double h0 = center.y + a0 * du.y + b0 * dv.y;
        double da = (a1 - a0) * du.y, db = (b1 - b0) * dv.y;
        boolean lower = h0 + Math.max(0, da) + Math.max(0, db) <= 0;
        if (lower || h0 + Math.min(0, da) + Math.min(0, db) >= 0) {
            vertex(vc, pose, a0, b0, lower);
            vertex(vc, pose, a1, b0, lower);
            vertex(vc, pose, a1, b1, lower);
            vertex(vc, pose, a0, b1, lower);
            return;
        }

        // 歩行時は地平線が斜めになる。上下の円をまたいでUVが補間されないよう両側を別に描く。
        a[0] = a[3] = a0;
        a[1] = a[2] = a1;
        b[0] = b[1] = b0;
        b[2] = b[3] = b1;
        heights[0] = h0;
        heights[1] = h0 + da;
        heights[2] = h0 + da + db;
        heights[3] = h0 + db;
        clipped(vc, pose, false);
        clipped(vc, pose, true);
    }

    private void clipped(VertexConsumer vc, PoseStack.Pose pose, boolean lower) {
        int n = 0;
        for (int i = 0, j = 3; i < 4; j = i++) {
            double prev = heights[j], next = heights[i];
            if (prev * next < 0) {
                double t = prev / (prev - next);
                cutA[n] = (float) (a[j] + (a[i] - a[j]) * t);
                cutB[n++] = (float) (b[j] + (b[i] - b[j]) * t);
            }
            if (lower ? next <= 0 : next >= 0) {
                cutA[n] = a[i];
                cutB[n++] = b[i];
            }
        }
        // QUADS のまま三角形は末尾を重ね、五角形は四角形と三角形に分ける。
        for (int i = 1; i + 1 < n; i += 2) {
            vertex(vc, pose, cutA[0], cutB[0], lower);
            vertex(vc, pose, cutA[i], cutB[i], lower);
            vertex(vc, pose, cutA[i + 1], cutB[i + 1], lower);
            int last = Math.min(i + 2, n - 1);
            vertex(vc, pose, cutA[last], cutB[last], lower);
        }
    }

    private void vertex(VertexConsumer vc, PoseStack.Pose pose, float a, float b, boolean lower) {
        float d = ArtificialSkyPanelRenderer.OFFSET;
        float x = 0.5F + d * normal.getStepX() + a * u.getStepX() + b * v.getStepX();
        float y = 0.5F + d * normal.getStepY() + a * u.getStepY() + b * v.getStepY();
        float z = 0.5F + d * normal.getStepZ() + a * u.getStepZ() + b * v.getStepZ();
        double dx = center.x + a * du.x + b * dv.x;
        double dy = center.y + a * du.y + b * dv.y;
        double dz = center.z + a * du.z + b * dv.z;
        double scale = ArtificialSkyTexture.RADIUS / (Math.sqrt(dx * dx + dy * dy + dz * dz) + Math.abs(dy));
        FxDraw.uvVertex(vc, pose, x, y, z, (float) ((lower ? 0.75 : 0.25) + dx * scale * 0.5), (float) (0.5 + dz * scale),
                FxDraw.FULL_BRIGHT, 0xFFFFFF, 255, 0, 1, 0);
    }
}
