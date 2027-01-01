package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/** 重力レンズの影と歪みが、画面の端でも、遠近どおりに写る円盤や景色と同じ所に出るか（1.0.1 で修正）。 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class LensFrameGameTests {
    private LensFrameGameTests() {}

    private static final float ASPECT = 16 / 9F;

    /** 視野角 100 の画面。歩くときの揺れ（投影行列に入る移動と回転）も足せる。 */
    private static Matrix4f screen(boolean walking) {
        Matrix4f proj = new Matrix4f().perspective((float) Math.toRadians(100), ASPECT, 0.05F, 512);
        return walking ? proj.translate(0.06F, -0.08F, 0).rotateZ(0.02F).rotateX(0.05F) : proj;
    }

    private static Vector3f uv(Matrix4f proj, Vector3f at) {
        Vector4f clip = proj.transform(new Vector4f(at, 1));
        return new Vector3f(clip.x / clip.w * 0.5F + 0.5F, clip.y / clip.w * 0.5F + 0.5F, 1);
    }

    /** 黒い球の輪郭（中心への視線に垂直な円）は、画面のどこにあっても、平面で同じ半径の円になり、描く範囲に収まる。 */
    @GameTest(template = "empty")
    public static void lensShadowKeepsItsShapeAwayFromTheMiddle(GameTestHelper h) {
        float radius = 1.3F;
        for (boolean walking : new boolean[]{false, true}) {
            Matrix4f proj = screen(walking);
            Vector4f e = new Matrix4f(proj).invert().transform(new Vector4f(0, 0, 1, 0));
            Vector3f eye = new Vector3f(e.x, e.y, e.z).div(e.w);
            for (Vector3f center : new Vector3f[]{new Vector3f(0, 0, -6), new Vector3f(7, 1, -5), new Vector3f(-6, 4, -5), new Vector3f(2, -5, -5)}) {
                LensFrame frame = LensFrame.of(proj, center);
                float[] rect = frame.bounds(frame.length(radius));
                Vector3f axis = new Vector3f(center).sub(eye).normalize();
                Vector3f side = new Vector3f(axis).cross(0, 1, 0).normalize(), up = new Vector3f(side).cross(axis);
                for (int i = 0; i < 24; i++) {
                    double a = Math.PI * i / 12;
                    Vector3f rim = new Vector3f(center).fma(radius * (float) Math.cos(a), side).fma(radius * (float) Math.sin(a), up);
                    Vector3f at = uv(proj, rim), plane = frame.toLens().transform(new Vector3f(at));
                    float seen = (float) Math.hypot(plane.x / plane.z, plane.y / plane.z);
                    h.assertTrue(Math.abs(seen - frame.length(radius)) < 1.0E-3F,
                            "rim at " + center + " is " + seen + " from the middle, want " + frame.length(radius));
                    h.assertTrue(rect[0] <= at.x + 1e-4F && rect[1] <= at.y + 1e-4F && rect[2] >= at.x - 1e-4F && rect[3] >= at.y - 1e-4F,
                            "rim outside the drawn rectangle at " + center);
                    Vector3f back = frame.toScreen().transform(new Vector3f(plane.x / plane.z, plane.y / plane.z, 1));
                    h.assertTrue(Math.abs(back.x / back.z - at.x) < 1e-3F && Math.abs(back.y / back.z - at.y) < 1e-3F, "round trip at " + center);
                }
            }
        }
        h.succeed();
    }

    /** 画面の中央のレンズは、これまでと同じ: 平面は画面の縦の UV と同じで、z は奥行き1あたり1。 */
    @GameTest(template = "empty")
    public static void lensInTheMiddleMatchesTheScreen(GameTestHelper h) {
        LensFrame frame = LensFrame.of(screen(false), new Vector3f(0, 0, -6));
        for (float u = 0; u <= 1; u += 0.25F) {
            for (float v = 0; v <= 1; v += 0.25F) {
                Vector3f plane = frame.toLens().transform(new Vector3f(u, v, 1));
                h.assertTrue(Math.abs(plane.x - (u - 0.5F) * ASPECT) < 1e-4F && Math.abs(plane.y - (v - 0.5F)) < 1e-4F
                        && Math.abs(plane.z - 1) < 1e-4F, "plane " + plane + " at " + u + ", " + v);
            }
        }
        h.succeed();
    }

    /** 手に持った物の歪みは、画面のどこにあっても画面の上の円のまま。 */
    @GameTest(template = "empty")
    public static void heldLensStaysRoundOnTheScreen(GameTestHelper h) {
        Matrix4f proj = screen(false);
        Vector3f center = new Vector3f(1.2F, -0.6F, -1), middle = uv(proj, center);
        LensFrame frame = LensFrame.flat(proj, center);
        float reach = frame.length(0.3F);
        float[] rect = frame.bounds(reach);
        for (int i = 0; i < 24; i++) {
            double a = Math.PI * i / 12;
            Vector3f at = new Vector3f(middle.x + reach * (float) Math.cos(a) / ASPECT, middle.y + reach * (float) Math.sin(a), 1);
            Vector3f plane = frame.toLens().transform(new Vector3f(at));
            h.assertTrue(Math.abs(Math.hypot(plane.x / plane.z, plane.y / plane.z) - reach) < 1e-3, "round at step " + i);
            h.assertTrue(rect[0] <= at.x + 1e-4F && rect[1] <= at.y + 1e-4F && rect[2] >= at.x - 1e-4F && rect[3] >= at.y - 1e-4F, "inside the rectangle at step " + i);
        }
        h.succeed();
    }

    /** 雲の層の同じ側にあるレンズだけが、雲を先に描かせる。 */
    @GameTest(template = "empty")
    public static void lensesAskForCloudsBehindThem(GameTestHelper h) {
        h.assertTrue(LensOrder.cloudsBehind(64, 70, 192), "a reactor on the ground has the clouds behind it");
        h.assertTrue(LensOrder.cloudsBehind(250, 260, 192), "above the clouds");
        h.assertFalse(LensOrder.cloudsBehind(250, 70, 192), "the clouds cover a reactor seen from above them");
        h.assertFalse(LensOrder.cloudsBehind(64, 260, 192), "the clouds cover a lens above them");
        h.assertFalse(LensOrder.cloudsBehind(64, 70, Double.NaN), "a dimension without clouds");
        h.succeed();
    }
}
